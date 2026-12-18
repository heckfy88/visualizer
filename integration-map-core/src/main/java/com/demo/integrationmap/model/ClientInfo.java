package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A Feign client.
 *
 * @param name       {@code name}/{@code value} of {@code @FeignClient}, placeholders resolved
 * @param contextId  {@code contextId}, when set
 * @param url        resolved url; {@code null} when the client has none (load-balanced by name).
 *                   Still contains {@code ${...}} when a placeholder has no value.
 * @param urlSource  raw value before resolution, e.g. {@code ${clients.product-catalog.url}}
 * @param path       resolved {@code path} attribute ("" when not set)
 * @param pathSource raw {@code path} attribute when it differs from {@code path}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ClientInfo(String name, String contextId, String url, String urlSource, String path, String pathSource) {
}
