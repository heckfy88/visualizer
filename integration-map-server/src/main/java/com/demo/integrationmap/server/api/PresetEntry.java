package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Where a preset trace starts. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PresetEntry(
        String service,
        String method,
        String path,
        String topic,
        String operation) {
}
