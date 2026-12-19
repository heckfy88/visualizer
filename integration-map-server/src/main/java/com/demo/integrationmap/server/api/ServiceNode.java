package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

/** A service on the map. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServiceNode(
        String id,
        String name,
        String reportedName,
        String team,
        String description,
        String status,
        String lastSeen,
        String staleSince,
        String lastError,
        boolean hub,
        List<String> callers,
        List<String> callees,
        String publicUrl,
        String swaggerUrl,
        String contextPath,
        String libraryVersion,
        String descriptorGeneratedAt,
        List<String> operations,
        Counts counts,
        Map<String, Integer> issueCounts,
        Coverage coverage) {
}
