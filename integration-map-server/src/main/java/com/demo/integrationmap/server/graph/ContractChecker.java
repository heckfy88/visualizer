package com.demo.integrationmap.server.graph;

import com.demo.integrationmap.server.api.ContractFinding;
import com.demo.integrationmap.server.api.Side;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compares what a writer sends with what a reader expects, field by field (nested objects and array items
 * too), resolving {@code $ref}s within each side's own schemas. Depth-limited and cycle-safe.
 * <ul>
 * <li>a field the reader expects and the writer doesn't have: ERROR if the reader requires it, otherwise WARN
 * (in a REST request, an optional field the caller doesn't send is normal)</li>
 * <li>different types: ERROR (integer into number is fine)</li>
 * <li>writer enum values the reader doesn't know: WARN</li>
 * <li>fields the writer sends and the reader ignores: fine</li>
 * <li>either side unknown (String, Map, Object): UNKNOWN, no finding</li>
 * </ul>
 */
public final class ContractChecker {

    private static final int MAX_DEPTH = 6;

    /** Result of one direction (request, response or payload). */
    public enum Status { ABSENT, UNKNOWN, OK, MISMATCH }

    public record Result(Status status, List<ContractFinding> findings) {
    }

    private ContractChecker() {
    }

    /**
     * @param part        REQUEST, RESPONSE or PAYLOAD
     * @param restRequest true for REST requests: optional fields the caller doesn't send are fine
     */
    public static Result compare(String part, SchemaSide writer, SchemaSide reader, boolean restRequest) {
        if (!writer.present() && !reader.present()) {
            return new Result(Status.ABSENT, List.of());
        }
        if (!writer.present() || !reader.present() || writer.unknown() || reader.unknown()) {
            return new Result(Status.UNKNOWN, List.of());
        }
        Walk walk = new Walk(part, writer, reader, restRequest);
        walk.compare(writer.root(), reader.root(), "", 0);
        return new Result(walk.findings.isEmpty() ? Status.OK : Status.MISMATCH, walk.findings);
    }

    private static final class Walk {
        private final String part;
        private final SchemaSide writer;
        private final SchemaSide reader;
        private final boolean restRequest;
        private final List<ContractFinding> findings = new ArrayList<>();
        private final Map<JsonNode, Set<JsonNode>> visited = new IdentityHashMap<>();

        Walk(String part, SchemaSide writer, SchemaSide reader, boolean restRequest) {
            this.part = part;
            this.writer = writer;
            this.reader = reader;
            this.restRequest = restRequest;
        }

        void compare(JsonNode writerNode, JsonNode readerNode, String path, int depth) {
            if (depth > MAX_DEPTH) {
                return;
            }
            String writerModel = SchemaSide.modelName(writerNode);
            String readerModel = SchemaSide.modelName(readerNode);
            JsonNode w = writer.deref(writerNode);
            JsonNode r = reader.deref(readerNode);
            if (w == null || r == null) {
                return;
            }
            Set<JsonNode> seen = visited.computeIfAbsent(w, k -> java.util.Collections.newSetFromMap(new IdentityHashMap<>()));
            if (!seen.add(r)) {
                return; // already compared this pair: cycle or shared model
            }
            if (freeForm(w) || freeForm(r)) {
                return;
            }
            String wt = type(w);
            String rt = type(r);
            if (wt != null && rt != null && !wt.equals(rt) && !("integer".equals(wt) && "number".equals(rt))) {
                findings.add(new ContractFinding(part, display(path), "TYPE_MISMATCH", "ERROR",
                        label(path) + ": " + writer.service() + " отправляет " + describe(w) + ", а " + reader.service()
                                + " ожидает " + describe(r) + ".",
                        new Side(writer.service(), writerModel, describe(w), null, null),
                        new Side(reader.service(), readerModel, describe(r), null, null)));
                return;
            }
            JsonNode readerProps = r.get("properties");
            if (readerProps != null && readerProps.isObject()) {
                JsonNode writerProps = w.get("properties");
                Set<String> required = names(r.get("required"));
                Iterator<Map.Entry<String, JsonNode>> it = readerProps.fields();
                while (it.hasNext()) {
                    Map.Entry<String, JsonNode> property = it.next();
                    String name = property.getKey();
                    String childPath = path.isEmpty() ? name : path + "." + name;
                    JsonNode writerProp = writerProps == null ? null : writerProps.get(name);
                    if (writerProp == null) {
                        boolean isRequired = required.contains(name);
                        if (restRequest && !isRequired) {
                            continue;
                        }
                        JsonNode readerProp = reader.deref(property.getValue());
                        String severity = isRequired ? "ERROR" : "WARN";
                        String message = isRequired
                                ? reader.service() + " требует поле " + childPath + ", но " + writer.service() + " его не отправляет."
                                : reader.service() + " читает поле " + childPath + ", но " + writer.service() + " его никогда не отправляет.";
                        findings.add(new ContractFinding(part, childPath, "MISSING_FIELD", severity, message,
                                new Side(writer.service(), writerModel, null, null, null),
                                new Side(reader.service(), readerModel, readerProp == null ? null : describe(readerProp),
                                        isRequired, null)));
                    } else {
                        compare(writerProp, property.getValue(), childPath, depth + 1);
                    }
                }
            }
            if ("array".equals(rt)) {
                JsonNode wi = w.get("items");
                JsonNode ri = r.get("items");
                if (wi != null && ri != null) {
                    compare(wi, ri, path + "[]", depth + 1);
                }
            }
            JsonNode writerEnum = w.get("enum");
            JsonNode readerEnum = r.get("enum");
            if (writerEnum != null && writerEnum.isArray() && readerEnum != null && readerEnum.isArray()) {
                Set<String> known = names(readerEnum);
                Set<String> unknown = new LinkedHashSet<>();
                for (JsonNode value : writerEnum) {
                    if (!known.contains(value.asText())) {
                        unknown.add(value.asText());
                    }
                }
                if (!unknown.isEmpty()) {
                    findings.add(new ContractFinding(part, display(path), "UNKNOWN_ENUM_VALUES", "WARN",
                            label(path) + ": " + writer.service() + " может отправить " + unknown + ", а "
                                    + reader.service() + " таких значений не знает.",
                            new Side(writer.service(), writerModel, describe(w), null, new ArrayList<>(names(writerEnum))),
                            new Side(reader.service(), readerModel, describe(r), null, new ArrayList<>(known))));
                }
            }
        }

        private static String display(String path) {
            return path.isEmpty() ? "(корень)" : path;
        }

        private static String label(String path) {
            return path.isEmpty() ? "Тело" : path;
        }
    }

    /** OpenAPI type, inferring object/array from properties/items. */
    static String type(JsonNode schema) {
        JsonNode type = schema.get("type");
        if (type != null && type.isTextual()) {
            return type.asText();
        }
        if (schema.has("properties")) {
            return "object";
        }
        if (schema.has("items")) {
            return "array";
        }
        return null;
    }

    /** Objects with no declared properties (maps, Object) can't be compared. */
    static boolean freeForm(JsonNode schema) {
        if (schema.has("allOf") || schema.has("oneOf") || schema.has("anyOf")) {
            return true;
        }
        String type = type(schema);
        return ("object".equals(type) || type == null) && !schema.has("properties") && !schema.has("enum");
    }

    static String describe(JsonNode schema) {
        String type = type(schema);
        if (type == null) {
            return "any";
        }
        JsonNode format = schema.get("format");
        if (format != null && format.isTextual()) {
            return type + " (" + format.asText() + ")";
        }
        if (schema.has("enum")) {
            return type + " enum";
        }
        return type;
    }

    private static Set<String> names(JsonNode array) {
        Set<String> result = new HashSet<>();
        if (array != null && array.isArray()) {
            for (JsonNode node : array) {
                result.add(node.asText());
            }
        }
        return result;
    }
}
