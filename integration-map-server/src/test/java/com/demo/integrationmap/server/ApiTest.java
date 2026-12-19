package com.demo.integrationmap.server;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The API with one unreachable service: it stays on the map as NO_DATA. */
@SpringBootTest(properties = {
        "integration-map.services[0].name=ghost-service",
        "integration-map.services[0].url=http://127.0.0.1:9",
        "integration-map.data-dir=target/test-data",
        "integration-map.poll-interval=1h",
        "integration-map.retry-interval=1h",
        "integration-map.connect-timeout=200ms"
})
@AutoConfigureMockMvc
class ApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void graphKeepsUnreachableServicesAsPlaceholders() throws Exception {
        mvc.perform(post("/api/refresh")).andExpect(status().isOk())
                .andExpect(jsonPath("$.servicesConfigured").value(1))
                .andExpect(jsonPath("$.servicesUp").value(0));
        mvc.perform(get("/api/graph")).andExpect(status().isOk())
                .andExpect(jsonPath("$.services[0].name").value("ghost-service"))
                .andExpect(jsonPath("$.services[0].status").value("NO_DATA"))
                .andExpect(jsonPath("$.issues[0].code").value("SERVICE_UNREACHABLE"));
        mvc.perform(get("/api/descriptors/ghost-service")).andExpect(status().isNotFound());
        mvc.perform(get("/api/trace").param("from", "topic:nope")).andExpect(status().isNotFound());
    }

    @Test
    void spaRoutesFallBackToIndexHtml() throws Exception {
        mvc.perform(get("/process").param("preset", "card-issue")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("integration-map-test-index")));
        mvc.perform(get("/api/nope")).andExpect(status().isNotFound());
    }
}
