package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrationsEndpointTest {

    @Test
    void answers503UntilTheScanIsDone() {
        DescriptorHolder holder = new DescriptorHolder();
        IntegrationsEndpoint endpoint = new IntegrationsEndpoint(holder);
        assertThat(endpoint.integrations().getStatus()).isEqualTo(503);
        holder.set(JsonNodeFactory.instance.objectNode().put("formatVersion", 1));
        assertThat(endpoint.integrations().getStatus()).isEqualTo(200);
        assertThat(endpoint.integrations().getBody().get("formatVersion").asInt()).isEqualTo(1);
    }
}
