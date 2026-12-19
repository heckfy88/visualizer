package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The web and mobile apps, calling every UI endpoint. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChannelsNode(
        String id,
        String name,
        List<String> endpoints) {
}
