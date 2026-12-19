package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** A system outside the map. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExternalNode(
        String id,
        String name,
        String host,
        String url,
        List<String> callers,
        List<String> services,
        List<String> links,
        List<String> issues) {
}
