package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A payload, request or response type.
 *
 * @param type    Java type, generics included, e.g. {@code java.util.List<com.x.Foo>}
 * @param schema  name of the schema in {@link Descriptor#schemas()} when the type is a named model
 * @param inline  the schema itself when the type isn't a named model (arrays, primitives)
 * @param unknown true when nothing can be said about the content (String, byte[], Map, Object)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record TypeRef(String type, String schema, JsonNode inline, Boolean unknown) {

    public boolean unknownContent() {
        return Boolean.TRUE.equals(unknown);
    }
}
