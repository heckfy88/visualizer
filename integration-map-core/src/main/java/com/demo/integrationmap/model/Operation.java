package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

/**
 * One integration point of one service. Fields that don't apply to the kind are null.
 *
 * @param id               unique within the service and stable across restarts of the same build, e.g.
 *                         {@code REST_IN:POST /api/v1/x}, {@code REST_OUT:Client#method},
 *                         {@code KAFKA_IN:Class#method}, {@code KAFKA_OUT:Class#method:topic},
 *                         {@code SCHEDULED:Class#method}
 * @param handler          {@code fully.qualified.Class#method} of the code behind the operation
 * @param location         {@code Class#method:line} when known (always set for KAFKA_OUT)
 * @param technical        marked with {@code @IntegrationInfo(technical = true)}
 * @param triggers         for entry operations: outgoing operation ids this entry causes, in code order
 * @param triggersComplete false when the call-graph walk hit its depth limit or failed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Operation(
        String id,
        OperationKind kind,
        HttpInfo http,
        ClientInfo client,
        KafkaInfo kafka,
        ScheduleInfo schedule,
        String handler,
        String location,
        String description,
        Boolean technical,
        List<Param> params,
        TypeRef request,
        TypeRef response,
        TypeRef payload,
        List<String> triggers,
        Boolean triggersComplete) {

    public boolean markedTechnical() {
        return Boolean.TRUE.equals(technical);
    }

    public boolean hasDescription() {
        return description != null && !description.isBlank();
    }

    public Builder toBuilder() {
        Builder b = new Builder();
        b.id = id;
        b.kind = kind;
        b.http = http;
        b.client = client;
        b.kafka = kafka;
        b.schedule = schedule;
        b.handler = handler;
        b.location = location;
        b.description = description;
        b.technical = technical;
        b.params = params == null ? null : new ArrayList<>(params);
        b.request = request;
        b.response = response;
        b.payload = payload;
        b.triggers = triggers == null ? null : new ArrayList<>(triggers);
        b.triggersComplete = triggersComplete;
        return b;
    }

    public static Builder builder(OperationKind kind) {
        Builder b = new Builder();
        b.kind = kind;
        return b;
    }

    /** Mutable builder, handy while collecting. */
    public static final class Builder {
        public String id;
        public OperationKind kind;
        public HttpInfo http;
        public ClientInfo client;
        public KafkaInfo kafka;
        public ScheduleInfo schedule;
        public String handler;
        public String location;
        public String description;
        public Boolean technical;
        public List<Param> params;
        public TypeRef request;
        public TypeRef response;
        public TypeRef payload;
        public List<String> triggers;
        public Boolean triggersComplete;

        public Operation build() {
            return new Operation(id, kind, http, client, kafka, schedule, handler, location,
                    description == null || description.isBlank() ? null : description.trim(),
                    technical, params == null || params.isEmpty() ? null : List.copyOf(params),
                    request, response, payload,
                    triggers == null ? null : List.copyOf(triggers), triggersComplete);
        }
    }
}
