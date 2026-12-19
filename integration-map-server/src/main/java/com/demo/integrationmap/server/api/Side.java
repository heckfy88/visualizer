package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** One side of a contract finding. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Side(
        String service,
        String schema,
        String type,
        Boolean required,
        List<String> values) {
}
