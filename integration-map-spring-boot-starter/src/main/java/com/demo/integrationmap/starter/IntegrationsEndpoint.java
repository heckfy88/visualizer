package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.boot.actuate.endpoint.web.annotation.WebEndpoint;

/**
 * {@code GET /actuator/integrations}: what this service exposes, calls, publishes, consumes and
 * runs on a schedule. Answers 503 until the startup scan has finished.
 */
@WebEndpoint(id = "integrations")
public class IntegrationsEndpoint {

    private final DescriptorHolder holder;

    public IntegrationsEndpoint(DescriptorHolder holder) {
        this.holder = holder;
    }

    @ReadOperation
    public WebEndpointResponse<JsonNode> integrations() {
        JsonNode descriptor = holder.get();
        if (descriptor == null) {
            ObjectNode pending = JsonNodeFactory.instance.objectNode();
            pending.put("status", "SCANNING");
            pending.put("message", "Сканирование интеграций ещё идёт. Повторите через несколько секунд.");
            return new WebEndpointResponse<>(pending, WebEndpointResponse.STATUS_SERVICE_UNAVAILABLE);
        }
        return new WebEndpointResponse<>(descriptor, WebEndpointResponse.STATUS_OK);
    }
}
