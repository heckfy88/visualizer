package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

/** Response of GET /api/graph. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GraphResponse(
        String generatedAt,
        List<ServiceNode> services,
        List<OperationNode> operations,
        List<TopicNode> topics,
        List<ExternalNode> externals,
        List<GhostNode> ghosts,
        ChannelsNode channels,
        List<Link> links,
        List<Issue> issues,
        List<Preset> presets,
        Map<String, Map<String, JsonNode>> schemas,
        Stats stats,
        /* "LIVE": services are polled; "SNAPSHOT": read offline from a folder of descriptors */
        String mode,
        /* SNAPSHOT only: ISO instant of the newest descriptor file */
        String snapshotTakenAt,
        /* integration-map.title: shown under the app name; optional */
        String title) {
}
