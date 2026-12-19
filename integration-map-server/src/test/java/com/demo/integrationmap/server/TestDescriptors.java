package com.demo.integrationmap.server;

import com.demo.integrationmap.model.ClientInfo;
import com.demo.integrationmap.model.Descriptor;
import com.demo.integrationmap.model.HttpInfo;
import com.demo.integrationmap.model.KafkaInfo;
import com.demo.integrationmap.model.Operation;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.ResolvedBy;
import com.demo.integrationmap.model.ScheduleInfo;
import com.demo.integrationmap.model.ServiceInfo;
import com.demo.integrationmap.model.TypeRef;
import com.demo.integrationmap.server.collect.ServiceState;
import com.demo.integrationmap.server.config.MapProperties;
import com.demo.integrationmap.server.graph.GraphBuilder;
import com.demo.integrationmap.server.graph.MapGraph;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A tiny DSL for synthetic descriptors in tests. */
public final class TestDescriptors {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MapProperties properties = new MapProperties();
    private final Map<String, Builder> services = new LinkedHashMap<>();

    public static TestDescriptors map() {
        return new TestDescriptors();
    }

    public MapProperties properties() {
        return properties;
    }

    public Builder service(String name, String url) {
        MapProperties.Service config = new MapProperties.Service();
        config.setName(name);
        config.setUrl(url);
        properties.getServices().add(config);
        Builder builder = new Builder(name, config);
        services.put(name, builder);
        return builder;
    }

    public MapGraph build() {
        List<ServiceState> states = new ArrayList<>();
        Instant now = Instant.parse("2026-12-18T00:00:00Z");
        for (Builder builder : services.values()) {
            ServiceState state = ServiceState.initial(builder.config);
            if (!builder.noData) {
                state = state.up(builder.descriptor(), "{}", now);
            }
            states.add(state);
        }
        return GraphBuilder.build(properties, states, now);
    }

    public static JsonNode json(String json) {
        try {
            return MAPPER.readTree(json.replace('\'', '"'));
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static TypeRef ref(String schema) {
        return new TypeRef("x." + schema, schema, null, null);
    }

    public final class Builder {
        private final String name;
        private final MapProperties.Service config;
        private final List<Operation> operations = new ArrayList<>();
        private final Map<String, JsonNode> schemas = new LinkedHashMap<>();
        private String contextPath = "";
        private boolean noData;

        Builder(String name, MapProperties.Service config) {
            this.name = name;
            this.config = config;
        }

        public Builder contextPath(String contextPath) {
            this.contextPath = contextPath;
            return this;
        }

        public Builder noData() {
            this.noData = true;
            return this;
        }

        public Builder schema(String name, String json) {
            schemas.put(name, json(json));
            return this;
        }

        public Builder restIn(String method, String path, TypeRef request, TypeRef response, String... triggers) {
            Operation.Builder b = Operation.builder(OperationKind.REST_IN);
            b.id = "REST_IN:" + method + " " + path;
            b.http = new HttpInfo(method, path);
            b.request = request;
            b.response = response;
            b.triggers = List.of(triggers);
            b.triggersComplete = true;
            operations.add(b.build());
            return this;
        }

        public Builder restOut(String id, String clientName, String url, String clientPath, String method, String path,
                               TypeRef request, TypeRef response) {
            Operation.Builder b = Operation.builder(OperationKind.REST_OUT);
            b.id = "REST_OUT:" + id;
            b.client = new ClientInfo(clientName, null, url, null, clientPath, null);
            b.http = new HttpInfo(method, path);
            b.request = request;
            b.response = response;
            operations.add(b.build());
            return this;
        }

        public Builder kafkaIn(String id, List<String> topics, String pattern, TypeRef payload, String... triggers) {
            Operation.Builder b = Operation.builder(OperationKind.KAFKA_IN);
            b.id = "KAFKA_IN:" + id;
            b.kafka = KafkaInfo.listener(topics, pattern, name, null, null);
            b.payload = payload;
            b.triggers = List.of(triggers);
            b.triggersComplete = true;
            operations.add(b.build());
            return this;
        }

        public Builder kafkaOut(String id, String topic, TypeRef payload) {
            Operation.Builder b = Operation.builder(OperationKind.KAFKA_OUT);
            b.id = "KAFKA_OUT:" + id + ":" + (topic == null ? "unresolved-1" : topic);
            b.kafka = KafkaInfo.send(topic, topic == null ? ResolvedBy.UNRESOLVED : ResolvedBy.CONSTANT, null);
            b.payload = payload;
            operations.add(b.build());
            return this;
        }

        public Builder scheduled(String id, String cron, String... triggers) {
            Operation.Builder b = Operation.builder(OperationKind.SCHEDULED);
            b.id = "SCHEDULED:" + id;
            b.schedule = new ScheduleInfo(cron, null, null, null, null, null);
            b.triggers = List.of(triggers);
            b.triggersComplete = true;
            operations.add(b.build());
            return this;
        }

        /** An entry whose triggers are unknown (incomplete walk). */
        public Builder restInIncomplete(String method, String path) {
            Operation.Builder b = Operation.builder(OperationKind.REST_IN);
            b.id = "REST_IN:" + method + " " + path;
            b.http = new HttpInfo(method, path);
            b.triggers = List.of();
            b.triggersComplete = false;
            operations.add(b.build());
            return this;
        }

        public TestDescriptors and() {
            return TestDescriptors.this;
        }

        Descriptor descriptor() {
            return new Descriptor(1, "2026-12-18T00:00:00Z", new ServiceInfo(name, "Team", null, contextPath, "0.1.0"),
                    operations, schemas, List.of());
        }
    }
}
