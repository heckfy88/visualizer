package com.demo.integrationmap.server.graph;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PathsTest {

    @Test
    void normalizesSlashesAndTemplates() {
        assertThat(Paths.normalize("/a//b/")).isEqualTo("/a/b");
        assertThat(Paths.normalize("a/b")).isEqualTo("/a/b");
        assertThat(Paths.normalize("/cards/{cardId}/block")).isEqualTo("/cards/{}/block");
        assertThat(Paths.normalize("/items/{id:\\d{3}}")).isEqualTo("/items/{}");
        assertThat(Paths.normalize("")).isEqualTo("/");
    }

    @Test
    void joinsUrlPathClientPathAndMethodPath() {
        assertThat(Paths.join("/reference", "/api/v1/", "/branches/{branchCode}")).isEqualTo("/reference/api/v1/branches/{branchCode}");
        assertThat(Paths.join("", "", "/api/v1/x")).isEqualTo("/api/v1/x");
        assertThat(Paths.join("", null, "/")).isEqualTo("/");
    }

    @Test
    void segmentsMustBeEqualOrTemplates() {
        assertThat(Paths.score("/a/{}/c", "/a/{}/c")).isPositive();
        assertThat(Paths.score("/a/x/c", "/a/{}/c")).isPositive();
        assertThat(Paths.score("/a/x", "/a/x/c")).isEqualTo(-1);
        assertThat(Paths.score("/a/x", "/a/y")).isEqualTo(-1);
    }

    @Test
    void mostSpecificWins() {
        String called = Paths.normalize("/api/v1/cards/blocked");
        int literal = Paths.score(called, Paths.normalize("/api/v1/cards/blocked"));
        int template = Paths.score(called, Paths.normalize("/api/v1/cards/{cardId}"));
        assertThat(literal).isGreaterThan(template);
        assertThat(template).isPositive();
    }

    @Test
    void methodsMatchIncludingAny() {
        assertThat(Paths.methodsMatch("GET", "get")).isTrue();
        assertThat(Paths.methodsMatch("POST", "ANY")).isTrue();
        assertThat(Paths.methodsMatch("GET", "POST")).isFalse();
    }

    @Test
    void hostsIgnorePortsAndUserInfo() {
        assertThat(Hosts.host("http://user:pw@Product-Catalog-Service:8080/x")).isEqualTo("product-catalog-service");
        assertThat(Hosts.host("https://api.credit-bureau.example")).isEqualTo("api.credit-bureau.example");
        assertThat(Hosts.firstLabel("product-catalog-service.cards.svc.cluster.local")).isEqualTo("product-catalog-service");
        assertThat(Hosts.path("http://reference-data-service:8080/reference")).isEqualTo("/reference");
        assertThat(Hosts.path("http://x:1")).isEqualTo("");
        assertThat(Hosts.origin("http://x:1/a/b")).isEqualTo("http://x:1");
    }
}
