package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Response of GET /api/trace. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TraceResponse(
        String from,
        String title,
        String entryService,
        List<TraceNode> nodes,
        List<TraceLink> links,
        List<TraceStep> steps,
        boolean truncated,
        String truncatedReason) {
}
