package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What one service says about itself at {@code GET /actuator/integrations}. The contract between the
 * library and the server.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Descriptor(
        int formatVersion,
        String generatedAt,
        ServiceInfo service,
        List<Operation> operations,
        Map<String, JsonNode> schemas,
        List<Warning> warnings) {

    public static final int FORMAT_VERSION = 1;

    public Descriptor {
        operations = operations == null ? List.of() : List.copyOf(operations);
        schemas = schemas == null ? Map.of() : new TreeMap<>(schemas);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
