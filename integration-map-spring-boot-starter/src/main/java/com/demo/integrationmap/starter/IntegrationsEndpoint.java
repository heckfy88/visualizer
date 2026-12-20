package com.demo.integrationmap.starter;

import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.boot.actuate.endpoint.web.annotation.WebEndpoint;

/**
 * {@code GET /actuator/integrations}: what this service exposes, calls, publishes, consumes and
 * runs on a schedule. Answers 503 until the startup scan has finished.
 */
@WebEndpoint(id = "integrations")
public class IntegrationsEndpoint {

    /** Body while the scan runs. */
    static final String SCANNING = "{\"status\":\"SCANNING\",\"message\":"
            + "\"Сканирование интеграций ещё идёт. Повторите через несколько секунд.\"}";

    private final DescriptorHolder holder;

    public IntegrationsEndpoint(DescriptorHolder holder) {
        this.holder = holder;
    }

    /**
     * Ready-made JSON rather than an object: the response is then the same whichever Jackson the service's
     * actuator writes with (Jackson 2 on Spring Boot 3, Jackson 3 on Spring Boot 4).
     */
    @ReadOperation(produces = "application/json")
    public WebEndpointResponse<String> integrations() {
        String json = holder.json();
        if (json == null) {
            return new WebEndpointResponse<>(SCANNING, WebEndpointResponse.STATUS_SERVICE_UNAVAILABLE);
        }
        return new WebEndpointResponse<>(json, WebEndpointResponse.STATUS_OK);
    }
}
