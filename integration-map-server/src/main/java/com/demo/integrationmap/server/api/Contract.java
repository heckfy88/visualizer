package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Contract check result of a link. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Contract(
        String status,
        String severity,
        List<ContractFinding> findings) {
}
