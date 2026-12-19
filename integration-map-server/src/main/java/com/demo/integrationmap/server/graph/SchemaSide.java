package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.model.TypeRef;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * One service's view of a payload: the root schema plus that service's schemas for resolving {@code $ref}.
 */
public final class SchemaSide {

    private static final int MAX_DEPTH = 6;

    private final String service;
    private final Map<String, JsonNode> schemas;
    private final TypeRef ref;

    public SchemaSide(String service, Map<String, JsonNode> schemas, TypeRef ref) {
        this.service = service;
        this.schemas = schemas == null ? Map.of() : schemas;
        this.ref = ref;
    }

    public String service() {
        return service;
    }

    public TypeRef ref() {
        return ref;
    }

    public boolean present() {
        return ref != null;
    }

    public boolean unknown() {
        return ref != null && (ref.unknownContent() || root() == null);
    }

    /** The root schema, as a {@code $ref} node for named models, or the inline schema. */
    public JsonNode root() {
        if (ref == null) {
            return null;
        }
        if (ref.schema() != null) {
            if (!schemas.containsKey(ref.schema())) {
                return null;
            }
            ObjectNode node = JsonNodeFactory.instance.objectNode();
            node.put("$ref", "#/components/schemas/" + ref.schema());
            return node;
        }
        return ref.inline();
    }

    /** Follows {@code $ref}s within this service's schemas. */
    public JsonNode deref(JsonNode node) {
        JsonNode current = node;
        for (int i = 0; i < 10 && current != null; i++) {
            JsonNode refNode = current.get("$ref");
            if (refNode == null || !refNode.isTextual()) {
                return current;
            }
            current = schemas.get(refName(refNode.asText()));
        }
        return current;
    }

    public static String refName(String ref) {
        int slash = ref.lastIndexOf('/');
        return slash >= 0 ? ref.substring(slash + 1) : ref;
    }

    /** Name of the model a node refers to, if it's a {@code $ref}. */
    public static String modelName(JsonNode node) {
        JsonNode refNode = node == null ? null : node.get("$ref");
        return refNode != null && refNode.isTextual() ? refName(refNode.asText()) : null;
    }

    /** Every property path under the root ({@code a}, {@code a.b}, {@code items[].c}), depth-limited, cycle-safe. */
    public List<String> fieldPaths() {
        List<String> paths = new ArrayList<>();
        walkFields(root(), "", 0, new HashSet<>(), (path, schema) -> paths.add(path));
        return paths;
    }

    /** Visits every property: (path, property schema). */
    public void walkFields(BiConsumer<String, JsonNode> visitor) {
        walkFields(root(), "", 0, new HashSet<>(), visitor);
    }

    private void walkFields(JsonNode node, String prefix, int depth, Set<String> refsOnPath, BiConsumer<String, JsonNode> visitor) {
        if (node == null || depth > MAX_DEPTH) {
            return;
        }
        String model = modelName(node);
        if (model != null) {
            if (!refsOnPath.add(model)) {
                return; // cycle
            }
        }
        JsonNode schema = deref(node);
        if (schema == null) {
            if (model != null) {
                refsOnPath.remove(model);
            }
            return;
        }
        JsonNode properties = schema.get("properties");
        if (properties != null && properties.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = properties.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> property = it.next();
                String path = prefix.isEmpty() ? property.getKey() : prefix + "." + property.getKey();
                visitor.accept(path, property.getValue());
                walkFields(property.getValue(), path, depth + 1, refsOnPath, visitor);
            }
        }
        JsonNode items = schema.get("items");
        if (items != null && "array".equals(schema.path("type").asText())) {
            walkFields(items, prefix + "[]", depth + 1, refsOnPath, visitor);
        }
        if (model != null) {
            refsOnPath.remove(model);
        }
    }
}
