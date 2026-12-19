package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Nodes and links of one step. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TraceStep(
        int step,
        List<String> nodes,
        List<String> links) {
}
