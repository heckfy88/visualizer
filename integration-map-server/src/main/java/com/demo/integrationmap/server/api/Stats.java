package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** Numbers for the status bar and scripts. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Stats(
        int servicesConfigured,
        int servicesUp,
        int servicesStale,
        int servicesNoData,
        int operations,
        int links,
        int restLinks,
        int kafkaLinks,
        int topics,
        int externals,
        Map<String, Integer> issuesBySeverity,
        Map<String, Integer> issuesByCode) {
}
