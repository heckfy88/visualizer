package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Operation counts of a service. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Counts(
        int restIn,
        int restOut,
        int kafkaIn,
        int kafkaOut,
        int scheduled) {
}
