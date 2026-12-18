package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Something the scanner could not resolve, with where it is and how to fix it.
 *
 * @param code      one of {@link WarningCode} names (kept as a string so newer codes still parse)
 * @param operation id of the operation it is about, if any
 * @param location  {@code Class#method:line} when known
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Warning(String code, Severity severity, String operation, String location, String message) {

    public static Warning of(WarningCode code, String operation, String location, String message) {
        return new Warning(code.name(), code.severity(), operation, location, message);
    }
}
