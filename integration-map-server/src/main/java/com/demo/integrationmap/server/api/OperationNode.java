package com.demo.integrationmap.server.api;

import com.demo.integrationmap.model.ClientInfo;
import com.demo.integrationmap.model.HttpInfo;
import com.demo.integrationmap.model.KafkaInfo;
import com.demo.integrationmap.model.Param;
import com.demo.integrationmap.model.ScheduleInfo;
import com.demo.integrationmap.model.TypeRef;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** An operation, with its service in the id. Mirrors integration-map-ui/src/api/types.ts. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OperationNode(
        String id,
        String service,
        String operationId,
        String kind,
        String label,
        String description,
        boolean technical,
        String audience,
        boolean entry,
        HttpInfo http,
        String callPath,
        String callUrl,
        ClientInfo client,
        KafkaInfo kafka,
        ScheduleInfo schedule,
        String handler,
        String location,
        List<Param> params,
        TypeRef request,
        TypeRef response,
        TypeRef payload,
        List<String> triggers,
        Boolean triggersComplete,
        List<String> links,
        List<String> issues) {
}
