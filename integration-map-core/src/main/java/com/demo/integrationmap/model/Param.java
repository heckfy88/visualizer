package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A path, query, header or cookie parameter.
 *
 * @param in   path, query, header or cookie
 * @param type OpenAPI type: string, integer, number, boolean, array or object
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Param(@JsonProperty("in") String in, String name, String type, boolean required) {
}
