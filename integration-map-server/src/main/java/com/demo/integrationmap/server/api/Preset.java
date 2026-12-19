package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A named trace. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Preset(
        String id,
        String name,
        String description,
        PresetEntry entry,
        String from,
        boolean broken,
        String reason) {
}
