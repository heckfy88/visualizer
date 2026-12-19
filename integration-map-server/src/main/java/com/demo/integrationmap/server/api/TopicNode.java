package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** A Kafka topic. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TopicNode(
        String id,
        String name,
        List<String> producers,
        List<String> consumers,
        List<String> links,
        List<String> issues) {
}
