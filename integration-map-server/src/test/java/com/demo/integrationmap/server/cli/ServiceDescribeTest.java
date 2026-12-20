package com.demo.integrationmap.server.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code describe}: everything up to starting the second JVM (that part is checked on real jars). */
class ServiceDescribeTest {

    @TempDir
    Path tmp;

    @Test
    void jarsProfilesAndServiceProperties() throws IOException {
        Path a = Files.createFile(tmp.resolve("a-service.jar"));
        Path b = Files.createFile(tmp.resolve("b-service.jar"));

        ServiceDescribe.Options options = ServiceDescribe.parse(new String[]{
                a.toString(), "--profile=stage", b.toString(), "--spring.application.name=x", "--out=" + tmp.resolve("snap")});

        assertThat(options.targets()).extracting(ServiceDescribe.Target::label).containsExactly("a-service.jar", "b-service.jar");
        assertThat(options.serviceArgs()).containsExactly("--spring.profiles.active=stage", "--spring.application.name=x");
        assertThat(options.out()).isEqualTo(tmp.resolve("snap").toAbsolutePath().normalize());
        assertThat(options.bootLine()).isNull();
    }

    @Test
    void badUsage() throws IOException {
        Path jar = Files.createFile(tmp.resolve("service.jar"));
        assertThatThrownBy(() -> ServiceDescribe.parse(new String[]{"--profile=stage"}))
                .hasMessageContaining("Укажите jar");
        assertThatThrownBy(() -> ServiceDescribe.parse(new String[]{tmp.resolve("missing.jar").toString()}))
                .hasMessageContaining("Файл не найден");
        assertThatThrownBy(() -> ServiceDescribe.parse(new String[]{"--classpath=" + tmp}))
                .hasMessageContaining("--main-class");
        assertThatThrownBy(() -> ServiceDescribe.parse(new String[]{jar.toString(), "--classpath=" + tmp, "--main-class=a.B"}))
                .hasMessageContaining("либо jar-файлы, либо --classpath");
        assertThatThrownBy(() -> ServiceDescribe.parse(new String[]{jar.toString(), "--boot=2"}))
                .hasMessageContaining("3 или 4");
    }

    @Test
    void classpathOptionExpandsFolders() throws IOException {
        Path classes = Files.createDirectories(tmp.resolve("classes"));
        Path libs = Files.createDirectories(tmp.resolve("dependency"));
        Files.createFile(libs.resolve("b.jar"));
        Files.createFile(libs.resolve("a.jar"));
        Files.createFile(libs.resolve("notes.txt"));

        ServiceDescribe.Options options = ServiceDescribe.parse(new String[]{
                "--classpath=" + classes + java.io.File.pathSeparator + libs + "/*", "--main-class=com.acme.App", "--boot=4"});

        assertThat(options.targets()).singleElement().satisfies(target -> {
            assertThat(target.label()).isEqualTo("App");
            assertThat(target.classpath()).containsExactly(classes, libs.resolve("a.jar"), libs.resolve("b.jar"));
        });
        assertThat(options.mainClass()).isEqualTo("com.acme.App");
        assertThat(options.bootLine()).isEqualTo(4);
    }

    @Test
    void unpacksClassesAndLibrariesInClasspathIndexOrder() throws IOException {
        Path jar = bootJar(tmp.resolve("service.jar"), "com.acme.App", "3.5.6");

        ServiceDescribe.Layout layout = ServiceDescribe.unpack(jar, tmp.resolve("app"));

        assertThat(layout.mainClass()).isEqualTo("com.acme.App");
        assertThat(layout.bootVersion()).isEqualTo("3.5.6");
        Path app = tmp.resolve("app");
        assertThat(layout.classpath()).containsExactly(app.resolve("classes"), app.resolve("lib/zeta.jar"),
                app.resolve("lib/alpha.jar"), app.resolve("lib/unlisted.jar"));
        assertThat(app.resolve("classes/com/acme/App.class")).exists();
        assertThat(app.resolve("classes/application.yml")).hasContent("spring.application.name: card-service");
    }

    @Test
    void refusesEntriesOutsideTheFolder() throws IOException {
        Path jar = tmp.resolve("evil.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            entry(out, "BOOT-INF/classes/../../../escaped.txt", "x");
        }
        assertThatThrownBy(() -> ServiceDescribe.unpack(jar, tmp.resolve("app"))).hasMessageContaining("Подозрительный путь");
        assertThat(tmp.resolve("escaped.txt")).doesNotExist();
    }

    @Test
    void springBootLine() throws Exception {
        assertThat(ServiceDescribe.bootVersionFromLibraries(List.of(Path.of("lib/spring-boot-autoconfigure-4.1.4.jar"),
                Path.of("lib/spring-boot-4.1.4.jar")))).isEqualTo("4.1.4");
        assertThat(ServiceDescribe.bootVersionFromLibraries(List.of(Path.of("lib/spring-boot-starter-3.5.6.jar")))).isNull();
        assertThat(ServiceDescribe.bootLine("3.5.6")).isEqualTo(3);
        assertThat(ServiceDescribe.bootLine("4.1.4")).isEqualTo(4);
        assertThatThrownBy(() -> ServiceDescribe.bootLine("2.7.18")).hasMessageContaining("только 3.x и 4.x");
        assertThatThrownBy(() -> ServiceDescribe.bootLine(null)).hasMessageContaining("--boot=3");
    }

    @Test
    void starterFirstServiceNextBundleLibrariesLast() {
        Path classes = Path.of("app/classes");
        Path serviceJackson = Path.of("app/lib/jackson-databind-2.19.0.jar");
        List<Path> bundle = List.of(Path.of("bundle/asm-9.11.1.jar"), Path.of("bundle/integration-map-core-0.1.0.jar"),
                Path.of("bundle/integration-map-spring-boot-starter-0.1.0.jar"), Path.of("bundle/jackson-databind-2.21.4.jar"));

        assertThat(ServiceDescribe.classpath(bundle, List.of(classes, serviceJackson))).containsExactly(
                Path.of("bundle/integration-map-core-0.1.0.jar"), Path.of("bundle/integration-map-spring-boot-starter-0.1.0.jar"),
                classes, serviceJackson,
                Path.of("bundle/asm-9.11.1.jar"), Path.of("bundle/jackson-databind-2.21.4.jar"));
    }

    @Test
    void pathingJarWorksWithSpacesAndCyrillicInPaths() throws Exception {
        Path work = Files.createDirectories(tmp.resolve("work"));
        Path classes = Files.createDirectories(work.resolve("app/мои классы"));
        Files.writeString(classes.resolve("hello.txt"), "привет");
        Path outside = Files.createDirectories(tmp.resolve("project dir/target/classes"));
        Files.writeString(outside.resolve("outside.txt"), "outside");

        Path pathing = ServiceDescribe.pathingJar(work.resolve("classpath.jar"), List.of(classes, outside));

        try (JarFile jar = new JarFile(pathing.toFile())) {
            assertThat(jar.getManifest().getMainAttributes().getValue(Attributes.Name.CLASS_PATH))
                    .isEqualTo("app/%D0%BC%D0%BE%D0%B8%20%D0%BA%D0%BB%D0%B0%D1%81%D1%81%D1%8B/ ../project%20dir/target/classes/");
        }
        try (URLClassLoader loader = new URLClassLoader(new URL[]{pathing.toUri().toURL()}, null)) {
            assertThat(loader.getResource("hello.txt")).isNotNull();
            assertThat(loader.getResource("outside.txt")).isNotNull();
        }
    }

    @Test
    void describerReasonIsTheMarkedLine() throws IOException {
        Path log = tmp.resolve("describe.log");
        Files.writeString(log, "Starting...\n\tat x.y.Z\n" + ServiceDescribe.FAILURE_MARKER + "IllegalStateException: no config\n");
        assertThat(ServiceDescribe.describerReason(log)).isEqualTo("IllegalStateException: no config");
        Files.writeString(log, "Error: Could not find or load main class\n");
        assertThat(ServiceDescribe.describerReason(log)).isNull();
    }

    @Test
    void aJarWithoutStartClassIsReported() throws IOException {
        Path jar = tmp.resolve("plain.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            entry(out, "com/acme/Util.class", "x");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        int code = ServiceDescribe.run(new String[]{jar.toString(), "--out=" + tmp.resolve("snap")},
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(OutputStream.nullOutputStream()));

        assertThat(code).isEqualTo(1);
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("✗ plain.jar").contains("нет Start-Class")
                .contains("Готово 0 из 1.");
    }

    /** A jar laid out like spring-boot-maven-plugin's, with a class path index that reverses the entry order. */
    private static Path bootJar(Path file, String startClass, String bootVersion) throws IOException {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Main-Class", "org.springframework.boot.loader.launch.JarLauncher");
        attributes.putValue("Start-Class", startClass);
        attributes.putValue("Spring-Boot-Version", bootVersion);
        attributes.putValue("Spring-Boot-Classes", "BOOT-INF/classes/");
        attributes.putValue("Spring-Boot-Lib", "BOOT-INF/lib/");
        attributes.putValue("Spring-Boot-Classpath-Index", "BOOT-INF/classpath.idx");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file), manifest)) {
            entry(out, "org/springframework/boot/loader/launch/JarLauncher.class", "loader");
            entry(out, "BOOT-INF/classes/com/acme/App.class", "class");
            entry(out, "BOOT-INF/classes/application.yml", "spring.application.name: card-service");
            entry(out, "BOOT-INF/lib/alpha.jar", "a");
            entry(out, "BOOT-INF/lib/unlisted.jar", "u");
            entry(out, "BOOT-INF/lib/zeta.jar", "z");
            entry(out, "BOOT-INF/classpath.idx", "- \"BOOT-INF/lib/zeta.jar\"\n- \"BOOT-INF/lib/alpha.jar\"\n");
        }
        return file;
    }

    private static void entry(JarOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new JarEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
