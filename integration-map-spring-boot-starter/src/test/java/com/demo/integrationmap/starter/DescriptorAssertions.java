package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.fail;

/** Small helpers to read the descriptor JSON in tests. */
final class DescriptorAssertions {

    private DescriptorAssertions() {
    }

    static JsonNode op(JsonNode descriptor, String id) {
        for (JsonNode op : descriptor.get("operations")) {
            if (id.equals(op.path("id").asText())) {
                return op;
            }
        }
        return fail("No operation " + id + ". Have: " + ids(descriptor));
    }

    static boolean hasOp(JsonNode descriptor, String id) {
        return ids(descriptor).contains(id);
    }

    static List<String> ids(JsonNode descriptor) {
        List<String> ids = new ArrayList<>();
        descriptor.get("operations").forEach(op -> ids.add(op.path("id").asText()));
        return ids;
    }

    static List<String> idsStartingWith(JsonNode descriptor, String prefix) {
        return ids(descriptor).stream().filter(id -> id.startsWith(prefix)).toList();
    }

    static List<String> texts(JsonNode array) {
        if (array == null || array.isMissingNode() || array.isNull()) {
            return List.of();
        }
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    static List<JsonNode> warnings(JsonNode descriptor, String code) {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode warning : descriptor.get("warnings")) {
            if (code.equals(warning.path("code").asText())) {
                result.add(warning);
            }
        }
        return result;
    }

    static JsonNode param(JsonNode op, String name) {
        for (JsonNode param : op.path("params")) {
            if (name.equals(param.path("name").asText())) {
                return param;
            }
        }
        return fail("No param " + name + " in " + op);
    }
}
