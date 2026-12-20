package com.demo.integrationmap.server.cli;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@code export}: one fake service that answers, one that has no endpoint, one only reachable with a token. */
class SnapshotExportTest {

    HttpServer server;
    String base;
    final List<String> authorizations = new CopyOnWriteArrayList<>();

    @TempDir
    Path tmp;

    @BeforeEach
    void start() throws IOException {
        byte[] scoring = Files.readAllBytes(Path.of("src/test/resources/demo/scoring-service.json"));
        byte[] catalog = Files.readAllBytes(Path.of("src/test/resources/demo/product-catalog-service.json"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/actuator/integrations", exchange -> {
            exchange.sendResponseHeaders(200, scoring.length);
            exchange.getResponseBody().write(scoring);
            exchange.close();
        });
        server.createContext("/secured/actuator/integrations", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            authorizations.add(String.valueOf(auth));
            if (!"Bearer t0ken".equals(auth)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(200, catalog.length);
            exchange.getResponseBody().write(catalog);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void writesOneFilePerServiceAndReportsFailures() throws IOException {
        Path config = tmp.resolve("карта.yml");
        Files.writeString(config, """
                integration-map:
                  services:
                    - name: catalog
                      url: %s/secured
                      headers:
                        Authorization: Bearer t0ken
                    - name: nowhere
                      url: %s/nothing-here
                """.formatted(base, base));
        Path out = tmp.resolve("snap");
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        int code = SnapshotExport.run(new String[]{"--config=" + config, "--out=" + out, base},
                new PrintStream(stdout, true, StandardCharsets.UTF_8), System.err);
        String printed = stdout.toString(StandardCharsets.UTF_8);

        assertThat(code).as(printed).isEqualTo(1);
        assertThat(out.resolve("catalog.json")).exists();                       // configured name
        assertThat(out.resolve("scoring-service.json")).exists();              // name reported by the service
        assertThat(out.resolve("nowhere.json")).doesNotExist();
        assertThat(Files.readString(out.resolve("scoring-service.json"))).contains("\"name\" : \"scoring-service\"");
        assertThat(authorizations).containsExactly("Bearer t0ken");
        assertThat(printed).contains("✓ catalog", "✓ scoring-service", "✗ nowhere", "HTTP 404", "Выгружено 2 из 3",
                "--snapshot=" + out);
    }

    @Test
    void headerOptionAppliesToEveryService() {
        Path out = tmp.resolve("snap");
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        int code = SnapshotExport.run(new String[]{"--out=" + out, "--header=Authorization: Bearer t0ken",
                        "catalog=" + base + "/secured/actuator/integrations"},
                new PrintStream(stdout, true, StandardCharsets.UTF_8), System.err);
        assertThat(code).as(stdout.toString(StandardCharsets.UTF_8)).isZero();
        assertThat(out.resolve("catalog.json")).exists();
    }

    @Test
    void parsesServiceArguments() {
        var plain = SnapshotExport.serviceFromArg("http://host:8080/ctx/");
        assertThat(plain.getName()).isNull();
        assertThat(plain.effectiveDescriptorUrl()).isEqualTo("http://host:8080/ctx/actuator/integrations");
        var named = SnapshotExport.serviceFromArg("scoring=https://scoring.test/actuator/integrations");
        assertThat(named.getName()).isEqualTo("scoring");
        assertThat(named.getUrl()).isEqualTo("https://scoring.test");
        assertThat(named.effectiveDescriptorUrl()).isEqualTo("https://scoring.test/actuator/integrations");
        assertThatThrownBy(() -> SnapshotExport.serviceFromArg("scoring")).isInstanceOf(Cli.UsageException.class);
        assertThat(SnapshotExport.plural(1, "сервис", "сервиса", "сервисов")).isEqualTo("1 сервис");
        assertThat(SnapshotExport.plural(3, "сервис", "сервиса", "сервисов")).isEqualTo("3 сервиса");
        assertThat(SnapshotExport.plural(11, "сервис", "сервиса", "сервисов")).isEqualTo("11 сервисов");
        assertThat(SnapshotExport.plural(22, "сервис", "сервиса", "сервисов")).isEqualTo("22 сервиса");
    }

    @Test
    void serverOptionsBecomeSpringProperties() {
        assertThat(Cli.serverArgs(new String[]{"--snapshot=" + tmp, "--port=9000", "--server.address=127.0.0.1"}))
                .containsExactly("--integration-map.snapshot-dir=" + tmp.toAbsolutePath().normalize(), "--server.port=9000",
                        "--server.address=127.0.0.1");
        assertThatThrownBy(() -> Cli.serverArgs(new String[]{"--snapshot=" + tmp.resolve("nope")}))
                .isInstanceOf(Cli.UsageException.class).hasMessageContaining("не найдена");
        assertThat(Cli.serverArgs(new String[]{"--config=" + tmp}))
                .containsExactly("--spring.config.additional-location=" + tmp.toAbsolutePath().normalize().toUri());
        assertThatThrownBy(() -> Cli.serverArgs(new String[]{"--config=" + tmp.resolve("nope.yml")}))
                .isInstanceOf(Cli.UsageException.class).hasMessageContaining("не найден");
    }
}
