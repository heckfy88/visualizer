package com.demo.integrationmap.starter.schema;

import com.demo.integrationmap.model.TypeRef;
import com.demo.integrationmap.starter.support.Types;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverterContextImpl;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.jackson.TypeNameResolver;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * OpenAPI 3.0 schemas for payloads, built with swagger-core's model converter (the engine springdoc
 * uses), so {@code @Schema} and Jakarta Validation constraints come along.
 * <p>
 * Uses its own converter, type-name resolver and a copy of the service's ObjectMapper, so the host's
 * springdoc and JSON settings are left alone. Names are short class names, made unique on clashes.
 */
public final class SchemaGenerator {

    private static final String REF_PREFIX = "#/components/schemas/";

    private final ModelConverterContextImpl context;
    private final ClassLoader classLoader;
    private final Map<String, Schema<?>> roots = new LinkedHashMap<>();
    private final Map<String, String> finalNames = new HashMap<>();
    private final List<String> failures = new ArrayList<>();

    /**
     * @param mapper a copy of the service's ObjectMapper: swagger-core registers a module on the mapper it
     *               gets, so never pass the original
     */
    public SchemaGenerator(ObjectMapper mapper, ClassLoader classLoader) {
        TypeNameResolver names = new TypeNameResolver() {
        };
        names.setUseFqn(true);
        this.context = new ModelConverterContextImpl(new ModelResolver(mapper, names));
        this.classLoader = classLoader;
    }

    /** Problems with individual types (they end up as unknown). */
    public List<String> failures() {
        return failures;
    }

    public void register(Type type) {
        if (type == null) {
            return;
        }
        String key = type.getTypeName();
        if (roots.containsKey(key)) {
            return;
        }
        if (Types.isUnstructured(type)) {
            roots.put(key, null);
            return;
        }
        try {
            roots.put(key, context.resolve(new AnnotatedType(type).resolveAsRef(true)));
        } catch (Throwable e) {
            roots.put(key, null);
            failures.add(key + ": " + e);
        }
    }

    /** All named schemas, by final name. Call after every type is registered. */
    public Map<String, JsonNode> finish() {
        Map<String, Schema> defined = new TreeMap<>(context.getDefinedModels());
        for (Map.Entry<String, Schema> entry : defined.entrySet()) {
            try {
                KotlinSupport.markNonNullRequired(entry.getKey(), entry.getValue(), classLoader);
            } catch (Throwable e) {
                failures.add(entry.getKey() + ": " + e);
            }
        }
        Map<String, List<String>> byShortName = new HashMap<>();
        for (String name : defined.keySet()) {
            byShortName.computeIfAbsent(shortName(name), k -> new ArrayList<>()).add(name);
        }
        for (Map.Entry<String, List<String>> entry : byShortName.entrySet()) {
            for (String name : entry.getValue()) {
                finalNames.put(name, entry.getValue().size() == 1 ? entry.getKey() : name.replace('$', '.'));
            }
        }
        Map<String, JsonNode> result = new TreeMap<>();
        for (Map.Entry<String, Schema> entry : defined.entrySet()) {
            result.put(finalNames.get(entry.getKey()), rewriteRefs(Json.mapper().valueToTree(entry.getValue())));
        }
        return result;
    }

    /** The reference for a registered type. Call after {@link #finish()}. */
    public TypeRef ref(Type type, boolean forceUnknown) {
        if (type == null) {
            return null;
        }
        String typeName = type.getTypeName();
        Schema<?> root = roots.get(typeName);
        if (forceUnknown || root == null) {
            return new TypeRef(typeName, null, null, Boolean.TRUE);
        }
        if (root.get$ref() != null && root.get$ref().startsWith(REF_PREFIX)) {
            String raw = root.get$ref().substring(REF_PREFIX.length());
            return new TypeRef(typeName, finalNames.getOrDefault(raw, raw), null, null);
        }
        return new TypeRef(typeName, null, rewriteRefs(Json.mapper().valueToTree(root)), null);
    }

    /** {@code com.x.Outer$Inner} → {@code Outer.Inner}; generic names lose their packages too. */
    static String shortName(String name) {
        return name.replaceAll("\\b(?:[a-z_][a-zA-Z0-9_]*\\.)+", "").replace('$', '.');
    }

    private JsonNode rewriteRefs(JsonNode node) {
        if (node instanceof ObjectNode object) {
            JsonNode ref = object.get("$ref");
            if (ref != null && ref.isTextual() && ref.asText().startsWith(REF_PREFIX)) {
                String raw = ref.asText().substring(REF_PREFIX.length());
                object.set("$ref", TextNode.valueOf(REF_PREFIX + finalNames.getOrDefault(raw, raw)));
            }
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                rewriteRefs(fields.next().getValue());
            }
        } else if (node instanceof ArrayNode array) {
            for (JsonNode item : array) {
                rewriteRefs(item);
            }
        }
        return node;
    }
}
