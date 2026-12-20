package com.demo.integrationmap.server.cli;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.server.collect.DescriptorFetcher;
import com.demo.integrationmap.server.collect.SnapshotFolder;
import com.demo.integrationmap.server.config.MapProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@code java -jar integration-map-server.jar export …}: fetches the descriptor of every service once and writes
 * {@code <out>/<service>.json}. The folder is what offline mode ({@code --snapshot=<out>}) reads, so the map can
 * be shown anywhere, without Docker and without access to the services.
 * <p>
 * Services come from the map configuration ({@code --config}, the same file the server uses) and/or from URLs on
 * the command line. The configuration is read by Spring Boot, so {@code ${ENV_VAR}} placeholders work.
 */
public final class SnapshotExport {

    /** Spring source of the export: binds {@code integration-map.*} and nothing else (no web server, no polling). */
    @EnableConfigurationProperties(MapProperties.class)
    static class ExportConfig {
    }

    record Options(List<String> springArgs, Path out, Map<String, String> headers, List<MapProperties.Service> services,
                   Path config) {
    }

    private SnapshotExport() {
    }

    /** Exit code: 0 all exported, 1 some failed, 2 bad usage or configuration. */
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
        MapProperties properties;
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ExportConfig.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .logStartupInfo(false)
                .properties("logging.level.root=WARN")
                .run(options.springArgs().toArray(String[]::new))) {
            properties = context.getBean(MapProperties.class);
        } catch (RuntimeException e) {
            err.println("Не удалось прочитать конфигурацию: " + rootMessage(e));
            return 2;
        }
        List<MapProperties.Service> services = new ArrayList<>(properties.getServices());
        services.addAll(options.services());
        if (services.isEmpty()) {
            err.println("Не указано ни одного сервиса: передайте --config=карта.yml или адреса сервисов.");
            err.println();
            Cli.printUsage(err);
            return 2;
        }
        return export(properties, services, options, out, err);
    }

    static Options parse(String[] args) {
        List<String> springArgs = new ArrayList<>();
        Path out = Path.of("snapshot");
        Map<String, String> headers = new LinkedHashMap<>();
        List<MapProperties.Service> services = new ArrayList<>();
        Path config = null;
        for (String arg : args) {
            String converted = Cli.common(arg);
            if (converted != null) {
                springArgs.add(converted);
                if (arg.startsWith("--config=")) {
                    config = Path.of(Cli.value(arg)).toAbsolutePath().normalize();
                }
            } else if (arg.startsWith("--out=")) {
                out = Path.of(Cli.value(arg));
            } else if (arg.startsWith("--header=")) {
                String header = Cli.value(arg);
                int colon = header.indexOf(':');
                if (colon <= 0) {
                    throw new Cli.UsageException("Заголовок должен выглядеть как \"Имя: значение\": " + header);
                }
                headers.put(header.substring(0, colon).trim(), header.substring(colon + 1).trim());
            } else if (arg.startsWith("--")) {
                springArgs.add(arg);
            } else {
                services.add(serviceFromArg(arg));
            }
        }
        return new Options(springArgs, out.toAbsolutePath().normalize(), headers, services, config);
    }

    /** {@code [name=]url}; a url that already ends with /actuator/integrations is used as is. */
    static MapProperties.Service serviceFromArg(String arg) {
        String name = null;
        String url = arg;
        int eq = arg.indexOf('=');
        int scheme = arg.indexOf("://");
        if (eq > 0 && (scheme < 0 || eq < scheme)) {
            name = arg.substring(0, eq).trim();
            url = arg.substring(eq + 1).trim();
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new Cli.UsageException("Ожидался адрес вида http://хост:порт[/context-path], а не: " + arg);
        }
        MapProperties.Service service = new MapProperties.Service();
        service.setName(name == null || name.isEmpty() ? null : name);
        String trimmed = url.replaceAll("/+$", "");
        if (trimmed.endsWith("/actuator/integrations")) {
            service.setDescriptorUrl(trimmed);
            service.setUrl(trimmed.substring(0, trimmed.length() - "/actuator/integrations".length()));
        } else {
            service.setUrl(trimmed);
        }
        return service;
    }

    private static int export(MapProperties properties, List<MapProperties.Service> services, Options options,
                              PrintStream out, PrintStream err) {
        try {
            Files.createDirectories(options.out());
        } catch (IOException e) {
            err.println("Не удалось создать папку " + options.out() + ": " + e.getMessage());
            return 2;
        }
        out.println("Выгружаю дескрипторы: " + plural(services.size(), "сервис", "сервиса", "сервисов") + " → " + options.out());
        List<DescriptorFetcher.Result> results;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            DescriptorFetcher fetcher = new DescriptorFetcher(properties.getConnectTimeout(), properties.getReadTimeout(), pool);
            List<CompletableFuture<DescriptorFetcher.Result>> futures = new ArrayList<>();
            for (MapProperties.Service service : services) {
                Map<String, String> headers = new LinkedHashMap<>(service.getHeaders());
                headers.putAll(options.headers());
                futures.add(CompletableFuture.supplyAsync(() -> fetcher.fetch(service.effectiveDescriptorUrl(), headers), pool));
            }
            results = futures.stream().map(CompletableFuture::join).toList();
        }
        ObjectMapper json = new ObjectMapper();
        Set<String> written = new HashSet<>();
        int ok = 0;
        int width = Math.max(24, services.stream().mapToInt(s -> displayName(s, null).length()).max().orElse(0));
        for (int i = 0; i < services.size(); i++) {
            MapProperties.Service service = services.get(i);
            DescriptorFetcher.Result result = results.get(i);
            String name = displayName(service, result.descriptor());
            String padded = String.format("%-" + width + "s", name);
            if (!result.ok()) {
                out.println("  ✗ " + padded + "  " + result.error());
                continue;
            }
            if (!written.add(name)) {
                out.println("  ✗ " + padded + "  уже выгружен по другому адресу — пропускаю " + service.effectiveDescriptorUrl());
                continue;
            }
            Path file = options.out().resolve(SnapshotFolder.fileName(name));
            try {
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.writeString(tmp, json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(result.json())));
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                out.println("  ✗ " + padded + "  не удалось записать " + file + ": " + e.getMessage());
                continue;
            }
            ok++;
            Descriptor descriptor = result.descriptor();
            int warnings = descriptor.warnings().size();
            out.println("  ✓ " + padded + "  " + plural(descriptor.operations().size(), "операция", "операции", "операций")
                    + (warnings == 0 ? "" : ", " + plural(warnings, "предупреждение", "предупреждения", "предупреждений"))
                    + "  → " + file.getFileName());
        }
        out.println();
        out.println("Выгружено " + ok + " из " + services.size() + ".");
        if (ok > 0) {
            out.println("Открыть карту без Docker и без доступа к сервисам:");
            out.println("  java -jar integration-map-server.jar --snapshot=" + options.out()
                    + (options.config() == null ? "" : " --config=" + options.config()));
        }
        return ok == services.size() ? 0 : 1;
    }

    /** The configured name, else the name the service reports, else its address. */
    private static String displayName(MapProperties.Service service, Descriptor descriptor) {
        if (service.getName() != null && !service.getName().isBlank()) {
            return service.getName();
        }
        if (descriptor != null && descriptor.service() != null && descriptor.service().name() != null
                && !descriptor.service().name().isBlank()) {
            return descriptor.service().name();
        }
        return service.getUrl() == null ? "?" : service.getUrl().replaceFirst("^https?://", "");
    }

    static String plural(int n, String one, String few, String many) {
        int mod100 = Math.abs(n) % 100;
        int mod10 = mod100 % 10;
        String word = mod100 >= 11 && mod100 <= 14 ? many : mod10 == 1 ? one : mod10 >= 2 && mod10 <= 4 ? few : many;
        return n + " " + word;
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.toString() : root.getMessage();
    }
}
