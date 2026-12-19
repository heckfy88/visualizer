package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.server.TestDescriptors;
import com.demo.integrationmap.server.api.Issue;
import com.demo.integrationmap.server.api.Link;
import com.demo.integrationmap.server.api.ServiceNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.demo.integrationmap.server.TestDescriptors.ref;
import static org.assertj.core.api.Assertions.assertThat;

class GraphBuilderTest {

    private static Link link(MapGraph graph, String from) {
        return graph.response().links().stream().filter(l -> l.from().equals(from)).findFirst().orElseThrow();
    }

    private static List<Issue> issues(MapGraph graph, String code) {
        return graph.response().issues().stream().filter(i -> i.code().equals(code)).toList();
    }

    @Test
    void matchesUrlPathClientPathAndContextPath() {
        MapGraph graph = TestDescriptors.map()
                .service("ref", "http://reference-data-service:8080/reference").contextPath("/reference")
                .restIn("GET", "/reference/api/v1/branches/{branchCode}", null, null).and()
                .service("app", "http://app:8080")
                .restOut("Ref#branch", "reference-data", "http://reference-data-service:8080/reference", "/api/v1",
                        "GET", "/branches/{code}", null, null).and()
                .build();
        Link link = link(graph, "app|REST_OUT:Ref#branch");
        assertThat(link.to()).isEqualTo("ref|REST_IN:GET /reference/api/v1/branches/{branchCode}");
        assertThat(link.status()).isEqualTo("OK");
    }

    @Test
    void mostSpecificEndpointWins() {
        MapGraph graph = TestDescriptors.map()
                .service("cards", "http://cards:8080")
                .restIn("GET", "/api/cards/{id}", null, null)
                .restIn("GET", "/api/cards/blocked", null, null).and()
                .service("app", "http://app:8080")
                .restOut("Cards#blocked", "cards", "http://cards:8080", "", "GET", "/api/cards/blocked", null, null)
                .restOut("Cards#one", "cards", "http://cards:8080", "", "GET", "/api/cards/{cardId:\\d+}", null, null).and()
                .build();
        assertThat(link(graph, "app|REST_OUT:Cards#blocked").to()).isEqualTo("cards|REST_IN:GET /api/cards/blocked");
        assertThat(link(graph, "app|REST_OUT:Cards#one").to()).isEqualTo("cards|REST_IN:GET /api/cards/{id}");
    }

    @Test
    void hostMatchesByFirstDnsLabelAndClientNameWithoutUrl() {
        MapGraph graph = TestDescriptors.map()
                .service("catalog-service", "http://catalog-service:8080")
                .restIn("GET", "/items", null, null).and()
                .service("app", "http://app:8080")
                .restOut("A#fqdn", "catalog", "http://catalog-service.cards.svc.cluster.local:80", "", "GET", "/items", null, null)
                .restOut("A#byName", "catalog-service", null, "", "GET", "/items", null, null).and()
                .build();
        assertThat(link(graph, "app|REST_OUT:A#fqdn").to()).isEqualTo("catalog-service|REST_IN:GET /items");
        assertThat(link(graph, "app|REST_OUT:A#byName").to()).isEqualTo("catalog-service|REST_IN:GET /items");
    }

    @Test
    void unknownHostIsAnExternalSystemAndMissingEndpointIsAGhost() {
        MapGraph graph = TestDescriptors.map()
                .service("catalog", "http://catalog:8080")
                .restIn("GET", "/items", null, null).and()
                .service("app", "http://app:8080")
                .restOut("Bureau#report", "credit-bureau", "https://api.bureau.example", "", "POST", "/v2/reports", null, null)
                .restOut("Catalog#missing", "catalog", "http://catalog:8080", "", "GET", "/nope", null, null)
                .restOut("Ghost#url", "ghost", "${missing.url}", "", "GET", "/x", null, null).and()
                .build();
        Link external = link(graph, "app|REST_OUT:Bureau#report");
        assertThat(external.to()).isEqualTo("ext:api.bureau.example");
        assertThat(external.status()).isEqualTo("EXTERNAL");
        assertThat(graph.response().externals()).singleElement().satisfies(e -> assertThat(e.name()).isEqualTo("credit-bureau"));

        Link missing = link(graph, "app|REST_OUT:Catalog#missing");
        assertThat(missing.status()).isEqualTo("BROKEN");
        assertThat(missing.to()).startsWith("ghost:endpoint:catalog|GET /nope");
        assertThat(issues(graph, "ENDPOINT_NOT_FOUND")).singleElement()
                .satisfies(i -> assertThat(i.severity()).isEqualTo("ERROR"));

        Link unresolved = link(graph, "app|REST_OUT:Ghost#url");
        assertThat(unresolved.status()).isEqualTo("UNRESOLVED");
        assertThat(unresolved.to()).isEqualTo("ghost:url:${missing.url}");
    }

    @Test
    void callToAServiceWithoutDataPointsAtTheService() {
        MapGraph graph = TestDescriptors.map()
                .service("catalog", "http://catalog:8080").noData().and()
                .service("app", "http://app:8080")
                .restOut("Catalog#items", "catalog", "http://catalog:8080", "", "GET", "/items", null, null).and()
                .build();
        Link link = link(graph, "app|REST_OUT:Catalog#items");
        assertThat(link.to()).isEqualTo("svc:catalog");
        assertThat(link.contract().status()).isEqualTo("NOT_CHECKED");
        assertThat(issues(graph, "SERVICE_UNREACHABLE")).singleElement()
                .satisfies(i -> assertThat(i.subjects()).containsExactly("svc:catalog"));
        assertThat(issues(graph, "ENDPOINT_NOT_FOUND")).isEmpty();
    }

    @Test
    void topicPatternsMatchKnownTopics() {
        MapGraph graph = TestDescriptors.map()
                .service("prod", "http://prod:8080")
                .kafkaOut("P#status", "card.production.status-changed", null)
                .kafkaOut("P#other", "card.other", null).and()
                .service("app", "http://app:8080")
                .kafkaIn("L#onStatus", List.of(), "card\\.production\\..*", null).and()
                .build();
        Link link = link(graph, "prod|KAFKA_OUT:P#status:card.production.status-changed");
        assertThat(link.to()).isEqualTo("app|KAFKA_IN:L#onStatus");
        assertThat(link(graph, "prod|KAFKA_OUT:P#other:card.other").to()).isEqualTo("topic:card.other");
        assertThat(issues(graph, "NO_CONSUMER")).singleElement()
                .satisfies(i -> assertThat(i.subjects()).containsExactly("topic:card.other"));
    }

    @Test
    void consumerWithoutProducerAndUnresolvedSend() {
        MapGraph graph = TestDescriptors.map()
                .service("n", "http://n:8080")
                .kafkaIn("L#onContacts", List.of("client.contacts.changed"), null, null)
                .kafkaOut("Audit#publish", null, null).and()
                .build();
        assertThat(link(graph, "topic:client.contacts.changed").to()).isEqualTo("n|KAFKA_IN:L#onContacts");
        assertThat(issues(graph, "NO_PRODUCER")).singleElement().satisfies(i -> assertThat(i.severity()).isEqualTo("WARN"));
        Link unresolved = link(graph, "n|KAFKA_OUT:Audit#publish:unresolved-1");
        assertThat(unresolved.status()).isEqualTo("UNRESOLVED");
        assertThat(unresolved.to()).isEqualTo("ghost:topic:n|KAFKA_OUT:Audit#publish:unresolved-1");
    }

    @Test
    void hubsAreCalledByManyAndCallNothing() {
        TestDescriptors map = TestDescriptors.map();
        map.service("dict", "http://dict:8080").restIn("GET", "/x", null, null);
        for (String caller : List.of("a", "b", "c")) {
            map.service(caller, "http://" + caller + ":8080")
                    .restOut("D#x", "dict", "http://dict:8080", "", "GET", "/x", null, null);
        }
        map.service("d", "http://d:8080").restOut("D#missing", "dict", "http://dict:8080", "", "GET", "/missing", null, null);
        MapGraph graph = map.build();
        ServiceNode dict = graph.service("dict");
        assertThat(dict.hub()).isTrue();
        assertThat(dict.callers()).containsExactly("a", "b", "c", "d"); // a call to a missing endpoint counts
        assertThat(graph.service("a").hub()).isFalse();
    }

    @Test
    void sensitiveFieldsToExternalSystems() {
        TestDescriptors map = TestDescriptors.map();
        map.properties().setSensitiveFieldPatterns(List.of("(?i)passport", "(?i)birth.?date"));
        map.service("scoring", "http://scoring:8080")
                .schema("Req", "{'type':'object','properties':{'passportNumber':{'type':'string'},'birthDate':{'type':'string'},'purpose':{'type':'string'}}}")
                .restOut("Bureau#report", "bureau", "https://bureau.example", "", "POST", "/r", ref("Req"), null);
        MapGraph graph = map.build();
        Link link = link(graph, "scoring|REST_OUT:Bureau#report");
        assertThat(link.sensitive()).extracting(f -> f.path()).containsExactly("passportNumber", "birthDate");
        assertThat(link.fields()).extracting(f -> f.path()).contains("purpose");
        assertThat(issues(graph, "SENSITIVE_TO_EXTERNAL")).singleElement()
                .satisfies(i -> assertThat(i.message()).contains("passportNumber, birthDate"));
    }

    @Test
    void uiAudienceTechnicalAndNoKnownCaller() {
        MapGraph graph = TestDescriptors.map()
                .service("svc", "http://svc:8080")
                .restIn("POST", "/ui/api/v1/things", null, null)
                .restIn("POST", "/internal/admin/evict", null, null)
                .restIn("GET", "/api/v1/things", null, null).and()
                .build();
        assertThat(graph.operation("svc|REST_IN:POST /ui/api/v1/things").audience()).isEqualTo("UI");
        assertThat(graph.operation("svc|REST_IN:POST /internal/admin/evict").technical()).isTrue();
        assertThat(graph.response().channels().endpoints()).containsExactly("svc|REST_IN:POST /ui/api/v1/things");
        assertThat(issues(graph, "NO_KNOWN_CALLER")).singleElement()
                .satisfies(i -> assertThat(i.subjects()).containsExactly("svc|REST_IN:GET /api/v1/things"));
    }
}
