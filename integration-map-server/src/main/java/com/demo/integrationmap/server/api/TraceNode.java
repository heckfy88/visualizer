package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A node of a traced process. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TraceNode(
        String id,
        String type,
        int step,
        String service,
        String operation,
        boolean hub,
        Boolean truncated) {
}
