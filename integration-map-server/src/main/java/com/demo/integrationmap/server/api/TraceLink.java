package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A link of a traced process. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TraceLink(
        String id,
        String type,
        String from,
        String to,
        int step,
        String via,
        String graphLink,
        String label,
        boolean possible,
        boolean inferred,
        boolean loop) {
}
