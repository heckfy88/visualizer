package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * @param method HTTP method, upper case; {@code ANY} when a mapping accepts every method
 * @param path   full path. For REST_IN it includes the context path and servlet path; for REST_OUT it
 *               is the method path only (the client url and {@code path} attribute are in {@link ClientInfo})
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record HttpInfo(String method, String path) {
}
