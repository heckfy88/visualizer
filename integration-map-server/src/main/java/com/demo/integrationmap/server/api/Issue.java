package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** A problem found on the map. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Issue(
        String id,
        String code,
        String severity,
        String message,
        String source,
        String service,
        List<String> subjects,
        String location,
        String hint) {
}
