package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A scheduled job. Exactly one of cron, fixedDelay and fixedRate is set, resolved.
 * Delays are ISO-8601 durations when they were written that way, otherwise milliseconds.
 *
 * @param source raw annotation value, e.g. {@code ${embossing.batch-cron:0 0 2 * * *}}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record ScheduleInfo(String cron, String fixedDelay, String fixedRate, String initialDelay, String zone, String source) {
}
