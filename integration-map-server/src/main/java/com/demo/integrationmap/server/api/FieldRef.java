package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A field a link carries. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldRef(
        String part,
        String path) {
}
