package com.demo.integrationmap.server.trace;

import com.demo.integrationmap.server.TestDescriptors;
import com.demo.integrationmap.server.api.TraceLink;
import com.demo.integrationmap.server.api.TraceNode;
import com.demo.integrationmap.server.api.TraceResponse;
import com.demo.integrationmap.server.graph.MapGraph;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TraceEngineTest {

    private static TraceNode node(TraceResponse trace, String id) {
        return trace.nodes().stream().filter(n -> n.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no node " + id + " in " + trace.nodes()));
    }

    private static TraceLink link(TraceResponse trace, String from, String to) {
        return trace.links().stream().filter(l -> l.from().equals(from) && l.to().equals(to)).findFirst()
                .orElseThrow(() -> new AssertionError("no link " + from + " -> " + to));
    }

    @Test
    void stepsFollowTriggersAcrossRestAndKafkaFromTheChannels() {
        MapGraph graph = TestDescriptors.map()
                .service("app", "http://app:8080")
                .restIn("POST", "/ui/apply", null, null, "REST_OUT:Catalog#get", "KAFKA_OUT:Pub#submit:submitted")
                .restOut("Catalog#get", "catalog", "http://catalog:8080", "", "GET", "/products/{id}", null, null)
                .kafkaOut("Pub#submit", "submitted", null).and()
                .service("catalog", "http://catalog:8080")
                .restIn("GET", "/products/{code}", null, null).and()
                .service("enrich", "http://enrich:8080")
                .kafkaIn("L#onSubmitted", List.of("submitted"), null, null).and()
                .build();
        TraceResponse trace = TraceEngine.trace(graph, "app|REST_IN:POST /ui/apply");
        assertThat(node(trace, "channels").step()).isZero();
        assertThat(node(trace, "app|REST_IN:POST /ui/apply").step()).isEqualTo(1);
        assertThat(node(trace, "catalog|REST_IN:GET /products/{code}").step()).isEqualTo(2);
        assertThat(node(trace, "topic:submitted").step()).isEqualTo(2);
        assertThat(node(trace, "enrich|KAFKA_IN:L#onSubmitted").step()).isEqualTo(2);
        assertThat(link(trace, "channels", "app|REST_IN:POST /ui/apply").type()).isEqualTo("CHANNEL");
        assertThat(link(trace, "topic:submitted", "enrich|KAFKA_IN:L#onSubmitted").via())
                .isEqualTo("app|KAFKA_OUT:Pub#submit:submitted");
        assertThat(trace.links()).noneMatch(TraceLink::possible);
        assertThat(trace.steps()).extracting(s -> s.step()).containsExactly(0, 1, 2);
    }

    @Test
    void scheduledContinuationIsInferredAndContinues() {
        MapGraph graph = TestDescriptors.map()
                .service("account", "http://account:8080")
                .restIn("POST", "/open", null, null, "KAFKA_OUT:Pub#opened:opened")
                .kafkaOut("Pub#opened", "opened", null).and()
                .service("emboss", "http://emboss:8080")
                .kafkaIn("L#onOpened", List.of("opened"), null, null)
                .scheduled("Job#nightly", "0 0 2 * * *", "KAFKA_OUT:Pub#ready:ready")
                .scheduled("Job#idle", "0 0 3 * * *")
                .kafkaOut("Pub#ready", "ready", null).and()
                .service("production", "http://production:8080")
                .kafkaIn("L#onReady", List.of("ready"), null, null).and()
                .build();
        TraceResponse trace = TraceEngine.trace(graph, "account|REST_IN:POST /open");
        TraceLink schedule = link(trace, "emboss|KAFKA_IN:L#onOpened", "emboss|SCHEDULED:Job#nightly");
        assertThat(schedule.type()).isEqualTo("SCHEDULE");
        assertThat(schedule.inferred()).isTrue();
        assertThat(schedule.label()).isEqualTo("cron 0 0 2 * * *");
        assertThat(node(trace, "emboss|SCHEDULED:Job#nightly").step()).isEqualTo(3);
        assertThat(node(trace, "production|KAFKA_IN:L#onReady").step()).isEqualTo(4);
        // a job that triggers nothing is not a continuation
        assertThat(trace.nodes()).noneMatch(n -> n.id().equals("emboss|SCHEDULED:Job#idle"));
    }

    @Test
    void loopsReuseActivationsAndAreMarked() {
        MapGraph graph = TestDescriptors.map()
                .service("a", "http://a:8080")
                .kafkaIn("L#onPing", List.of("ping"), null, null, "KAFKA_OUT:P#pong:pong")
                .kafkaOut("P#pong", "pong", null).and()
                .service("b", "http://b:8080")
                .kafkaIn("L#onPong", List.of("pong"), null, null, "KAFKA_OUT:P#ping:ping")
                .kafkaOut("P#ping", "ping", null).and()
                .build();
        TraceResponse trace = TraceEngine.trace(graph, "topic:ping");
        assertThat(node(trace, "topic:ping").step()).isZero();
        assertThat(node(trace, "a|KAFKA_IN:L#onPing").step()).isEqualTo(1);
        assertThat(node(trace, "b|KAFKA_IN:L#onPong").step()).isEqualTo(2);
        TraceLink back = link(trace, "topic:ping", "a|KAFKA_IN:L#onPing");
        assertThat(trace.links()).filteredOn(TraceLink::loop).isNotEmpty();
        assertThat(back.loop()).isFalse();
        assertThat(trace.nodes()).filteredOn(n -> n.id().equals("a|KAFKA_IN:L#onPing")).hasSize(1);
    }

    @Test
    void incompleteTriggersFollowEveryOutgoingOperationAsPossible() {
        MapGraph graph = TestDescriptors.map()
                .service("app", "http://app:8080")
                .restInIncomplete("POST", "/do")
                .kafkaOut("Pub#a", "a", null).and()
                .service("c", "http://c:8080")
                .kafkaIn("L#onA", List.of("a"), null, null).and()
                .build();
        TraceResponse trace = TraceEngine.trace(graph, "app|REST_IN:POST /do");
        assertThat(link(trace, "topic:a", "c|KAFKA_IN:L#onA").possible()).isTrue();
    }

    @Test
    void unknownEntryIsRejected() {
        MapGraph graph = TestDescriptors.map().service("app", "http://app:8080").restIn("GET", "/x", null, null).and().build();
        assertThatThrownBy(() -> TraceEngine.trace(graph, "app|REST_IN:GET /nope")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TraceEngine.trace(graph, "topic:nope")).isInstanceOf(IllegalArgumentException.class);
    }
}
