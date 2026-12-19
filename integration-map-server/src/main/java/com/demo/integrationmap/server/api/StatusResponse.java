package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** Response of GET /api/status, for scripts. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StatusResponse(
        int servicesConfigured,
        int servicesUp,
        int operations,
        int links,
        Map<String, Integer> issuesBySeverity,
        Map<String, Integer> issuesByCode) {
}
