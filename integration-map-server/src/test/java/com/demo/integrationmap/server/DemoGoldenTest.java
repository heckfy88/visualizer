package com.demo.integrationmap.server;

import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.DescriptorJson;
import com.demo.integrationmap.server.api.Issue;
import com.demo.integrationmap.server.api.Link;
import com.demo.integrationmap.server.api.Preset;
import com.demo.integrationmap.server.api.TraceResponse;
import com.demo.integrationmap.server.collect.ServiceState;
import com.demo.integrationmap.server.config.MapProperties;
import com.demo.integrationmap.server.graph.GraphBuilder;
import com.demo.integrationmap.server.graph.MapGraph;
import com.demo.integrationmap.server.trace.TraceEngine;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The 10 demo descriptors (captured from the running services) against map-config/application.yml must give
 * exactly the links and findings in scripts/expected-demo.json, and nothing else at ERROR or WARN.
 */
class DemoGoldenTest {

    private static MapGraph graph;
    private static JsonNode expected;

    @BeforeAll
    static void build() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("map-config", new FileSystemResource("../map-config/application.yml"));
        MapProperties properties = new Binder(ConfigurationPropertySources.from(sources))
                .bind("integration-map", MapProperties.class).get();
        List<ServiceState> states = new ArrayList<>();
        Instant now = Instant.parse("2026-12-18T19:00:00Z");
        for (MapProperties.Service service : properties.getServices()) {
            String json = Files.readString(Path.of("src/test/resources/demo/" + service.getName() + ".json"));
            Descriptor descriptor = DescriptorJson.read(json);
            states.add(ServiceState.initial(service).up(descriptor, json, now));
        }
        graph = GraphBuilder.build(properties, states, now);
        expected = new ObjectMapper().readTree(Path.of("../scripts/expected-demo.json").toFile());
    }

    @Test
    void allServicesAreUp() {
        assertThat(graph.response().stats().servicesConfigured()).isEqualTo(expected.get("servicesConfigured").asInt());
        assertThat(graph.response().stats().servicesUp()).isEqualTo(10);
    }

    @Test
    void exactlyTheExpectedLinks() {
        Set<String> actual = graph.response().links().stream()
                .map(l -> l.type() + " " + l.from() + " -> " + l.to() + " " + l.status())
                .collect(Collectors.toCollection(java.util.TreeSet::new));
        Set<String> wanted = new java.util.TreeSet<>();
        for (JsonNode link : expected.get("links")) {
            wanted.add(link.get("type").asText() + " " + link.get("from").asText() + " -> " + link.get("to").asText()
                    + " " + link.get("status").asText());
        }
        assertThat(actual).containsExactlyElementsOf(wanted);
    }

    @Test
    void everyPlantedFindingAndNothingElseAtErrorOrWarn() {
        List<Issue> issues = graph.response().issues();
        Set<String> matched = new HashSet<>();
        for (JsonNode finding : expected.get("findings")) {
            String code = finding.get("code").asText();
            String severity = finding.get("severity").asText();
            String subject = finding.get("subject").asText();
            Issue issue = issues.stream()
                    .filter(i -> i.code().equals(code) && i.severity().equals(severity) && i.subjects().get(0).equals(subject))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing " + severity + " " + code + " about " + subject
                            + ". Issues: " + issues.stream().map(i -> i.code() + " " + i.subjects()).toList()));
            for (JsonNode mention : finding.path("mentions")) {
                assertThat(issue.message()).as(code).contains(mention.asText());
            }
            matched.add(issue.id());
        }
        List<Issue> unexpected = issues.stream()
                .filter(i -> !matched.contains(i.id()) && !i.severity().equals("INFO"))
                .toList();
        assertThat(unexpected).as("unexpected ERROR/WARN issues").isEmpty();
    }

    @Test
    void hubsExternalsAndTechnicalEndpoints() {
        assertThat(graph.response().services().stream().filter(s -> s.hub()).map(s -> s.name()))
                .containsExactlyInAnyOrderElementsOf(texts(expected.get("hubs")));
        assertThat(graph.response().externals().stream().map(e -> e.name()))
                .containsExactlyInAnyOrderElementsOf(texts(expected.get("externals")));
        assertThat(graph.response().operations().stream().filter(o -> o.technical()).map(o -> o.id()))
                .containsExactlyInAnyOrderElementsOf(texts(expected.get("technical")));
    }

    @Test
    void sensitiveFieldsAndLineage() {
        for (JsonNode sensitive : expected.get("sensitive")) {
            Link link = graph.link(sensitive.get("link").asText());
            assertThat(link.sensitive().stream().map(f -> f.path()).distinct())
                    .containsExactlyInAnyOrderElementsOf(texts(sensitive.get("fields")));
        }
        String field = expected.get("lineage").get("field").asText();
        Set<String> carrying = graph.response().links().stream()
                .filter(l -> l.fields().stream().anyMatch(f -> f.path().equals(field) || f.path().endsWith("." + field)))
                .map(Link::id).collect(Collectors.toSet());
        assertThat(carrying).containsAll(texts(expected.get("lineage").get("mustInclude")));
    }

    @Test
    void presetTracesReachWhatTheSpecSays() {
        expected.get("traces").fields().forEachRemaining(entry -> {
            Preset preset = graph.preset(entry.getKey());
            assertThat(preset).as(entry.getKey()).isNotNull();
            assertThat(preset.broken()).as(entry.getKey() + ": " + preset.reason()).isFalse();
            TraceResponse trace = TraceEngine.trace(graph, preset.from());
            Set<String> nodes = trace.nodes().stream().map(n -> n.id()).collect(Collectors.toSet());
            assertThat(nodes).as(entry.getKey()).containsAll(texts(entry.getValue().get("mustReach")));
            for (JsonNode job : entry.getValue().path("scheduleContinuations")) {
                assertThat(trace.links()).as("schedule link to " + job.asText())
                        .anyMatch(l -> l.type().equals("SCHEDULE") && l.inferred() && l.to().equals(job.asText()));
            }
            assertThat(trace.truncated()).isFalse();
        });
    }

    private static List<String> texts(JsonNode array) {
        List<String> result = new ArrayList<>();
        array.forEach(n -> result.add(n.asText()));
        return result;
    }
}
