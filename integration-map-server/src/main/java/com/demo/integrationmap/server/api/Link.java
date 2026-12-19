package com.demo.integrationmap.server.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** A REST call or a Kafka producer-consumer pair. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Link(
        String id,
        String type,
        String from,
        String to,
        String fromService,
        String toService,
        String writer,
        String reader,
        String topic,
        String external,
        String ghost,
        String label,
        String status,
        String audience,
        boolean technical,
        String description,
        Contract contract,
        List<FieldRef> sensitive,
        List<FieldRef> fields,
        List<String> issues) {
}
