package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrationsEndpointTest {

    @Test
    void answers503UntilTheScanIsDone() throws Exception {
        DescriptorHolder holder = new DescriptorHolder();
        IntegrationsEndpoint endpoint = new IntegrationsEndpoint(holder);
        assertThat(endpoint.integrations().getStatus()).isEqualTo(503);
        assertThat(new ObjectMapper().readTree(endpoint.integrations().getBody()).get("status").asText()).isEqualTo("SCANNING");
        holder.set(JsonNodeFactory.instance.objectNode().put("formatVersion", 1).put("note", "Топик"));
        assertThat(endpoint.integrations().getStatus()).isEqualTo(200);
        assertThat(new ObjectMapper().readTree(endpoint.integrations().getBody()).get("note").asText()).isEqualTo("Топик");
    }

    @Test
    void namingStrategyFromSpringJacksonProperty() {
        assertThat(DescriptorBuilder.namingStrategy("SNAKE_CASE")).isSameAs(PropertyNamingStrategies.SNAKE_CASE);
        assertThat(DescriptorBuilder.namingStrategy("snake_case")).isSameAs(PropertyNamingStrategies.SNAKE_CASE);
        assertThat(DescriptorBuilder.namingStrategy("tools.jackson.databind.PropertyNamingStrategies$KebabCaseStrategy"))
                .isSameAs(PropertyNamingStrategies.KEBAB_CASE);
        assertThat(DescriptorBuilder.namingStrategy("com.fasterxml.jackson.databind.PropertyNamingStrategies.UpperCamelCaseStrategy"))
                .isSameAs(PropertyNamingStrategies.UPPER_CAMEL_CASE);
        assertThat(DescriptorBuilder.namingStrategy("NO_SUCH")).isNull();
        assertThat(DescriptorBuilder.namingStrategy(null)).isNull();
    }
}
