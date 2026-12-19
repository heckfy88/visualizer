package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Something a call or send points at that doesn't exist or can't be known. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GhostNode(
        String id,
        String type,
        String label,
        String service,
        String detail,
        List<String> callers,
        List<String> links,
        List<String> issues) {
}
