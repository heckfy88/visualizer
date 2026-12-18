package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Reading and writing descriptors. Lenient on input, so newer descriptors still parse. */
public final class DescriptorJson {

    private static final ObjectMapper MAPPER = newMapper();

    private DescriptorJson() {
    }

    public static ObjectMapper newMapper() {
        return JsonMapper.builder()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                .serializationInclusion(JsonInclude.Include.NON_NULL)
                .build();
    }

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    public static Descriptor read(String json) {
        try {
            return MAPPER.readValue(json, Descriptor.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Not a valid descriptor: " + e.getMessage(), e);
        }
    }

    public static Descriptor read(JsonNode json) {
        try {
            return MAPPER.treeToValue(json, Descriptor.class);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException("Not a valid descriptor: " + e.getMessage(), e);
        }
    }

    public static String write(Descriptor descriptor, boolean pretty) {
        try {
            return pretty ? MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(descriptor)
                    : MAPPER.writeValueAsString(descriptor);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
