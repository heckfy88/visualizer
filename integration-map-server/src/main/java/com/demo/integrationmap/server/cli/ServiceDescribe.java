package com.demo.integrationmap.server.cli;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;
import com.demo.integrationmap.server.collect.SnapshotFolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * {@code java -jar integration-map-server.jar describe СЕРВИС.jar…}: builds a service's descriptor from its jar,
 * without starting the service and without reaching anything it connects to, and writes {@code <out>/<service>.json}:
 * the folder offline mode ({@code --snapshot}) reads, the same as {@code export} writes.
 * <p>
 * The jar is unpacked to a temporary folder, and a second JVM runs the starter's {@code OfflineDescriber} on the
 * service's class path plus the starter for the service's Spring Boot line. This jar carries both starters, under
 * {@code offline/boot3} and {@code offline/boot4}. The service's main method runs until its application context is
 * loaded; no bean is created, and the scan reads the bean definitions.
 */
public final class ServiceDescribe {

    static final String DESCRIBER = "com.demo.integrationmap.starter.OfflineDescriber";
    static final String MAIN_CLASS_PROPERTY = "integration-map.offline.main-class";
    static final String OUT_PROPERTY = "integration-map.offline.out";
    static final String FAILURE_MARKER = "INTEGRATION-MAP-FAILED: ";
    static final Duration TIMEOUT = Duration.ofMinutes(10);

    private static final Pattern BOOT_JAR = Pattern.compile("spring-boot-(\\d+)\\.(\\d+)\\S*\\.jar");
    private static final int LOG_TAIL = 25;

    private ServiceDescribe() {
    }

    /** One service to describe: a jar, or a class path given by hand. */
    record Target(String label, Path jar, List<Path> classpath) {
    }

    record Options(List<Target> targets, Path out, List<String> serviceArgs, String mainClass, Path java,
                   Integer bootLine) {
    }

    /** The service's code: main class, Spring Boot version (null if unknown) and class path in order. */
    record Layout(String mainClass, String bootVersion, List<Path> classpath) {
    }

    /** Exit code: 0 all described, 1 some failed, 2 bad usage. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (Cli.wantsHelp(args)) {
            Cli.printUsage(out);
            return 0;
        }
        Options options;
        try {
            options = parse(args);
        } catch (Cli.UsageException e) {
            err.println(e.getMessage());
            err.println();
            Cli.printUsage(err);
            return 2;
        }
        try {
            Files.createDirectories(options.out());
        } catch (IOException e) {
            err.println("Не удалось создать папку " + options.out() + ": " + e.getMessage());
            return 2;
        }
        out.println("Строю дескрипторы без запуска сервисов: "
                + SnapshotExport.plural(options.targets().size(), "сервис", "сервиса", "сервисов") + " → " + options.out());
        int width = Math.max(24, options.targets().stream().mapToInt(t -> t.label().length()).max().orElse(0));
        Set<String> written = new HashSet<>();
        int ok = 0;
        for (Target target : options.targets()) {
            if (describe(target, options, written, width, out)) {
                ok++;
            }
        }
        out.println();
        out.println("Готово " + ok + " из " + options.targets().size() + ".");
        if (ok > 0) {
            out.println("Открыть карту:");
            out.println("  java -jar integration-map-server.jar --snapshot=" + options.out());
        }
        return ok == options.targets().size() ? 0 : 1;
    }

    static Options parse(String[] args) {
        List<Path> jars = new ArrayList<>();
        Path out = Path.of("snapshot");
        List<String> serviceArgs = new ArrayList<>();
        String mainClass = null;
        String classpath = null;
        Path java = null;
        Integer bootLine = null;
        for (String arg : args) {
            if (arg.startsWith("--out=")) {
                out = Path.of(Cli.value(arg));
            } else if (arg.startsWith("--profile=")) {
                serviceArgs.add("--spring.profiles.active=" + Cli.value(arg));
            } else if (arg.startsWith("--main-class=")) {
                mainClass = Cli.value(arg);
            } else if (arg.startsWith("--classpath=")) {
                classpath = Cli.value(arg);
            } else if (arg.startsWith("--java=")) {
                java = Path.of(Cli.value(arg));
                if (!Files.isRegularFile(java)) {
                    throw new Cli.UsageException("java не найдена: " + java.toAbsolutePath());
                }
            } else if (arg.startsWith("--boot=")) {
                String value = Cli.value(arg);
                if (!value.equals("3") && !value.equals("4")) {
                    throw new Cli.UsageException("--boot принимает 3 или 4, а не " + value);
                }
                bootLine = Integer.valueOf(value);
            } else if (arg.startsWith("--")) {
                serviceArgs.add(arg);
            } else {
                Path jar = Path.of(arg);
                if (!Files.isRegularFile(jar)) {
                    throw new Cli.UsageException("Файл не найден: " + jar.toAbsolutePath().normalize());
                }
                jars.add(jar.toAbsolutePath().normalize());
            }
        }
        List<Target> targets = new ArrayList<>();
        if (classpath != null) {
            if (!jars.isEmpty()) {
                throw new Cli.UsageException("Передайте либо jar-файлы, либо --classpath, но не всё сразу.");
            }
            if (mainClass == null) {
                throw new Cli.UsageException("С --classpath нужен и --main-class=… (класс с main, который запускает SpringApplication).");
            }
            targets.add(new Target(mainClass.substring(mainClass.lastIndexOf('.') + 1), null, parseClasspath(classpath)));
        } else {
            if (jars.isEmpty()) {
                throw new Cli.UsageException("Укажите jar сервиса: describe путь/к/сервису.jar");
            }
            if (mainClass != null && jars.size() > 1) {
                throw new Cli.UsageException("--main-class относится к одному сервису, а jar-файлов передано " + jars.size() + ".");
            }
            for (Path jar : jars) {
                targets.add(new Target(jar.getFileName().toString(), jar, null));
            }
        }
        return new Options(targets, out.toAbsolutePath().normalize(), serviceArgs, mainClass,
                java == null ? currentJava() : java, bootLine);
    }

    /** Entries separated by the platform's path separator; {@code dir/*} means every jar in dir. */
    static List<Path> parseClasspath(String value) {
        List<Path> result = new ArrayList<>();
        for (String raw : value.split(Pattern.quote(java.io.File.pathSeparator))) {
            String entry = raw.trim();
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.endsWith("/*") || entry.endsWith("\\*")) {
                Path dir = Path.of(entry.substring(0, entry.length() - 2));
                if (!Files.isDirectory(dir)) {
                    throw new Cli.UsageException("Папка не найдена: " + dir.toAbsolutePath().normalize());
                }
                try (Stream<Path> list = Files.list(dir)) {
                    list.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted()
                            .forEach(p -> result.add(p.toAbsolutePath().normalize()));
                } catch (IOException e) {
                    throw new Cli.UsageException("Не удалось прочитать папку " + dir + ": " + e.getMessage());
                }
            } else {
                Path path = Path.of(entry);
                if (!Files.exists(path)) {
                    throw new Cli.UsageException("Не найдено: " + path.toAbsolutePath().normalize());
                }
                result.add(path.toAbsolutePath().normalize());
            }
        }
        if (result.isEmpty()) {
            throw new Cli.UsageException("--classpath пуст.");
        }
        return result;
    }

    /** Describes one service and prints one line about it (plus the log tail on failure). */
    private static boolean describe(Target target, Options options, Set<String> written, int width, PrintStream out) {
        String padded = String.format("%-" + width + "s", target.label());
        Path work;
        try {
            work = Files.createTempDirectory("integration-map-describe-");
        } catch (IOException e) {
            out.println("  ✗ " + padded + "  не удалось создать временную папку: " + e.getMessage());
            return false;
        }
        Path log = work.resolve("describe.log");
        long started = System.nanoTime();
        try {
            Layout layout = target.jar() != null
                    ? unpack(target.jar(), work.resolve("app"))
                    : new Layout(options.mainClass(), null, target.classpath());
            String mainClass = options.mainClass() != null ? options.mainClass() : layout.mainClass();
            if (mainClass == null) {
                throw new Failure("в манифесте jar нет Start-Class: это не jar Spring Boot. Соберите сервис "
                        + "через spring-boot-maven-plugin (mvn package) или передайте --main-class=…");
            }
            String bootVersion = layout.bootVersion() != null ? layout.bootVersion() : bootVersionFromLibraries(layout.classpath());
            int line = options.bootLine() != null ? options.bootLine() : bootLine(bootVersion);
            List<Path> bundle = extractBundle(line, work.resolve("bundle"));
            if (bundle.isEmpty()) {
                throw new Failure("в этой сборке карты нет стартера для Spring Boot " + line
                        + ": соберите её через scripts/build-local.sh" + (line == 4 ? " (без -Dno-boot4)" : ""));
            }
            Path json = work.resolve("descriptor.json");
            Path pathingJar = pathingJar(work.resolve("classpath.jar"), classpath(bundle, layout.classpath()));
            List<String> command = new ArrayList<>();
            command.add(options.java().toString());
            command.add("-D" + MAIN_CLASS_PROPERTY + "=" + mainClass);
            command.add("-D" + OUT_PROPERTY + "=" + json);
            command.add("-cp");
            command.add(pathingJar.toString());
            command.add(DESCRIBER);
            command.addAll(options.serviceArgs());
            Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            if (!process.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new Failure("не уложился в " + TIMEOUT.toMinutes() + " минут", false);
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(json)) {
                String reason = describerReason(log);
                throw reason != null
                        ? new Failure("не удалось: " + reason, true)
                        : new Failure("процесс завершился с кодом " + process.exitValue(), false);
            }
            Descriptor descriptor = DescriptorJson.read(Files.readString(json));
            String name = descriptor.service() == null ? null : descriptor.service().name();
            if (name == null || name.isBlank()) {
                name = "application";
            }
            if (!written.add(name)) {
                out.println("  ✗ " + padded + "  сервис " + name + " уже описан другим jar — пропускаю");
                deleteQuietly(work);
                return false;
            }
            Path file = options.out().resolve(SnapshotFolder.fileName(name));
            ObjectMapper mapper = new ObjectMapper();
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(Files.readString(json))));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            int warnings = descriptor.warnings().size();
            long seconds = Math.max(1, Duration.ofNanos(System.nanoTime() - started).toSeconds());
            out.println("  ✓ " + padded + "  " + SnapshotExport.plural(descriptor.operations().size(), "операция", "операции", "операций")
                    + (warnings == 0 ? "" : ", " + SnapshotExport.plural(warnings, "предупреждение", "предупреждения", "предупреждений"))
                    + "  → " + file.getFileName()
                    + "  (Spring Boot " + (bootVersion == null ? line + ".x" : bootVersion) + ", " + seconds + " с)");
            if (name.equals("application")) {
                out.println("      имя сервиса не задано: передайте --spring.application.name=…");
            }
            deleteQuietly(work);
            return true;
        } catch (Failure e) {
            out.println("  ✗ " + padded + "  " + e.getMessage());
            if (e.explained) {
                keepOnlyLog(work, log, out, false);
                return false;
            }
        } catch (IOException e) {
            out.println("  ✗ " + padded + "  " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            out.println("  ✗ " + padded + "  прервано");
        } catch (RuntimeException e) {
            out.println("  ✗ " + padded + "  " + e);
        }
        keepOnlyLog(work, log, out, true);
        return false;
    }

    /** After a failure: the unpacked service goes, the log stays (and is shown, if asked). */
    private static void keepOnlyLog(Path work, Path log, PrintStream out, boolean showTail) {
        if (!Files.isRegularFile(log)) {
            deleteQuietly(work);
            return;
        }
        if (showTail) {
            List<String> tail = tail(log, LOG_TAIL);
            if (!tail.isEmpty()) {
                out.println("      последние строки журнала:");
                tail.forEach(l -> out.println("      | " + l));
            }
        }
        out.println("      журнал: " + log);
        try (Stream<Path> walk = Files.walk(work)) {
            walk.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(log) && !p.equals(work)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // a leftover temp file is harmless
                }
            });
        } catch (IOException ignored) {
            // same
        }
    }

    /** A failure whose message is for the user; explained: the message already says why, the log is detail. */
    static final class Failure extends Exception {
        final boolean explained;

        Failure(String message) {
            this(message, true);
        }

        Failure(String message, boolean explained) {
            super(message);
            this.explained = explained;
        }
    }

    /** The describer's own one-line reason, or null if it never got that far (then the log tail tells more). */
    static String describerReason(Path log) {
        for (String line : tail(log, 200)) {
            int at = line.indexOf(FAILURE_MARKER);
            if (at >= 0) {
                return line.substring(at + FAILURE_MARKER.length());
            }
        }
        return null;
    }

    /**
     * Unpacks a Spring Boot jar (or war): classes to {@code dir/classes}, libraries to {@code dir/lib}, in the
     * order of the jar's class path index when it has one.
     */
    static Layout unpack(Path jar, Path dir) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            Manifest manifest = file.getManifest();
            Attributes attributes = manifest == null ? new Attributes() : manifest.getMainAttributes();
            boolean war = file.getEntry("WEB-INF/") != null || jar.getFileName().toString().endsWith(".war");
            String classes = Objects.requireNonNullElse(attributes.getValue("Spring-Boot-Classes"),
                    war ? "WEB-INF/classes/" : "BOOT-INF/classes/");
            String lib = Objects.requireNonNullElse(attributes.getValue("Spring-Boot-Lib"),
                    war ? "WEB-INF/lib/" : "BOOT-INF/lib/");
            List<String> libPrefixes = war ? List.of(lib, "WEB-INF/lib-provided/") : List.of(lib);
            Path classesDir = Files.createDirectories(dir.resolve("classes"));
            Path libDir = Files.createDirectories(dir.resolve("lib"));
            Map<String, Path> libraries = new LinkedHashMap<>();
            Enumeration<JarEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory()) {
                    continue;
                }
                if (name.startsWith(classes)) {
                    copy(file, entry, inside(classesDir, name.substring(classes.length())));
                    continue;
                }
                for (String prefix : libPrefixes) {
                    if (name.startsWith(prefix) && name.endsWith(".jar") && name.indexOf('/', prefix.length()) < 0) {
                        Path target = inside(libDir, name.substring(prefix.length()));
                        copy(file, entry, target);
                        libraries.put(name, target);
                    }
                }
            }
            List<Path> classpath = new ArrayList<>();
            classpath.add(classesDir);
            String index = attributes.getValue("Spring-Boot-Classpath-Index");
            JarEntry indexEntry = index == null ? null : file.getJarEntry(index);
            if (indexEntry != null) {
                try (InputStream in = file.getInputStream(indexEntry)) {
                    for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                        String name = line.trim();
                        if (name.startsWith("- ")) {
                            name = name.substring(2).trim();
                        }
                        name = name.replace("\"", "");
                        Path library = libraries.remove(name);
                        if (library != null) {
                            classpath.add(library);
                        }
                    }
                }
            }
            classpath.addAll(libraries.values());
            return new Layout(attributes.getValue("Start-Class"), attributes.getValue("Spring-Boot-Version"), classpath);
        }
    }

    /** {@code spring-boot-3.5.6.jar} on the class path → 3.5.6; null if there is none. */
    static String bootVersionFromLibraries(List<Path> classpath) {
        for (Path entry : classpath) {
            Matcher m = BOOT_JAR.matcher(entry.getFileName().toString());
            if (m.matches()) {
                String name = entry.getFileName().toString();
                return name.substring("spring-boot-".length(), name.length() - ".jar".length());
            }
        }
        return null;
    }

    /** 3 or 4, from a version such as 3.5.6. */
    static int bootLine(String version) throws Failure {
        if (version == null) {
            throw new Failure("не удалось понять версию Spring Boot: передайте --boot=3 или --boot=4");
        }
        String major = version.split("\\.")[0];
        if (major.equals("3") || major.equals("4")) {
            return Integer.parseInt(major);
        }
        throw new Failure("Spring Boot " + version + " не поддерживается: только 3.x и 4.x");
    }

    /** The starter's bundle for this Spring Boot line, copied out of this jar. */
    static List<Path> extractBundle(int line, Path dir) throws IOException {
        Resource[] resources = new PathMatchingResourcePatternResolver(ServiceDescribe.class.getClassLoader())
                .getResources("classpath*:offline/boot" + line + "/*.jar");
        Files.createDirectories(dir);
        List<Path> jars = new ArrayList<>();
        for (Resource resource : resources) {
            String name = resource.getFilename();
            if (name == null || !name.endsWith(".jar")) {
                continue;
            }
            Path target = inside(dir, name);
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            jars.add(target);
        }
        jars.sort(Comparator.comparing(Path::toString));
        return jars;
    }

    /**
     * The describer's class path: the starter and core first (they win over an older copy in the service), then
     * the service, then the bundle's other libraries, which only fill in what the service lacks.
     */
    static List<Path> classpath(List<Path> bundle, List<Path> service) {
        List<Path> result = new ArrayList<>();
        bundle.stream().filter(ServiceDescribe::ownJar).forEach(result::add);
        result.addAll(service);
        bundle.stream().filter(p -> !ownJar(p)).forEach(result::add);
        return result;
    }

    private static boolean ownJar(Path jar) {
        return jar.getFileName().toString().startsWith("integration-map-");
    }

    /**
     * A jar with only a manifest whose Class-Path lists the class path: no command line grows too long (Windows
     * stops at 32 KB) and no path needs quoting or a particular encoding.
     */
    static Path pathingJar(Path file, List<Path> classpath) throws IOException {
        Path base = file.toAbsolutePath().getParent();
        StringJoiner entries = new StringJoiner(" ");
        for (Path entry : classpath) {
            entries.add(classPathEntry(base, entry));
        }
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.CLASS_PATH, entries.toString());
        try (JarOutputStream ignored = new JarOutputStream(Files.newOutputStream(file), manifest)) {
            // the manifest is all there is
        }
        return file;
    }

    /** A Class-Path entry: a URL relative to the pathing jar, ending with / for a folder. */
    static String classPathEntry(Path base, Path entry) {
        Path absolute = entry.toAbsolutePath().normalize();
        String text;
        try {
            StringJoiner parts = new StringJoiner("/");
            for (Path part : base.relativize(absolute)) {
                parts.add(URLEncoder.encode(part.toString(), StandardCharsets.UTF_8).replace("+", "%20"));
            }
            text = parts.toString();
        } catch (IllegalArgumentException e) {
            text = absolute.toUri().toString(); // another drive on Windows
        }
        if (Files.isDirectory(absolute) && !text.endsWith("/")) {
            text += "/";
        }
        return text;
    }

    private static Path currentJava() {
        return ProcessHandle.current().info().command().map(Path::of)
                .orElse(Path.of(System.getProperty("java.home"), "bin",
                        System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java"));
    }

    private static Path inside(Path dir, String relative) throws IOException {
        Path target = dir.resolve(relative).normalize();
        if (!target.startsWith(dir)) {
            throw new IOException("Подозрительный путь в архиве: " + relative);
        }
        Files.createDirectories(target.getParent());
        return target;
    }

    private static void copy(JarFile file, JarEntry entry, Path target) throws IOException {
        try (InputStream in = file.getInputStream(entry)) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static List<String> tail(Path file, int lines) {
        try {
            List<String> all = Files.readAllLines(file, StandardCharsets.UTF_8);
            return all.subList(Math.max(0, all.size() - lines), all.size());
        } catch (IOException | RuntimeException e) {
            try {
                // a log in the platform encoding
                List<String> all = Files.readAllLines(file, java.nio.charset.Charset.defaultCharset());
                return all.subList(Math.max(0, all.size() - lines), all.size());
            } catch (IOException | RuntimeException ignored) {
                return List.of();
            }
        }
    }

    private static void deleteQuietly(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // a leftover temp file is harmless
                }
            });
        } catch (IOException ignored) {
            // same
        }
    }
}
