package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One difference between what a writer sends and what a reader expects. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContractFinding(
        String part,
        String path,
        String problem,
        String severity,
        String message,
        Side writer,
        Side reader) {
}
