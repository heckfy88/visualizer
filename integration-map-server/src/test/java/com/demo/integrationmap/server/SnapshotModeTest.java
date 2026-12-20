package com.demo.integrationmap.server;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Offline mode: descriptors come from a folder, matched to configured services by file name or by the name the
 * service reports; files of services that aren't configured are added; a configured service without a file stays
 * as NO_DATA; refresh reads the folder again. The services' urls are unreachable on purpose: nothing is polled.
 */
@SpringBootTest(properties = {
        "integration-map.services[0].name=scoring-service",
        "integration-map.services[0].url=http://127.0.0.1:9",
        "integration-map.services[1].name=product-catalog-service",
        "integration-map.services[1].url=http://127.0.0.1:9",
        "integration-map.services[2].name=missing-service",
        "integration-map.services[2].url=http://127.0.0.1:9",
        "integration-map.data-dir=target/test-data-snapshot",
        "integration-map.title=Карточный процессинг",
        "integration-map.connect-timeout=200ms"
})
@AutoConfigureMockMvc
class SnapshotModeTest {

    static final Path DIR;

    static {
        try {
            DIR = Files.createTempDirectory("im-snapshot");
            copy("scoring-service.json", "scoring-service.json");
            copy("product-catalog-service.json", "catalog-saved-by-hand.json"); // matched by the reported name
            copy("card-account-service.json", "card-account-service.json");     // not configured: added
            Files.writeString(DIR.resolve("notes.json"), "{\"hello\": 1}");      // not a descriptor: skipped
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static void copy(String demo, String as) throws IOException {
        Files.copy(Path.of("src/test/resources/demo", demo), DIR.resolve(as));
    }

    @DynamicPropertySource
    static void snapshot(DynamicPropertyRegistry registry) {
        registry.add("integration-map.snapshot-dir", DIR::toString);
    }

    @Autowired
    MockMvc mvc;

    @Test
    void readsTheFolderAndRefreshReadsItAgain() throws Exception {
        mvc.perform(get("/api/graph")).andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("SNAPSHOT"))
                .andExpect(jsonPath("$.title").value("Карточный процессинг"))
                .andExpect(jsonPath("$.snapshotTakenAt", notNullValue()))
                .andExpect(jsonPath("$.services[0].name").value("scoring-service"))
                .andExpect(jsonPath("$.services[0].status").value("UP"))
                .andExpect(jsonPath("$.services[1].name").value("product-catalog-service"))
                .andExpect(jsonPath("$.services[1].status").value("UP"))
                .andExpect(jsonPath("$.services[2].name").value("missing-service"))
                .andExpect(jsonPath("$.services[2].status").value("NO_DATA"))
                .andExpect(jsonPath("$.services[2].lastError").value(containsString("missing-service.json")))
                .andExpect(jsonPath("$.services[3].name").value("card-account-service"))
                .andExpect(jsonPath("$.services[3].status").value("UP"))
                .andExpect(jsonPath("$.services.length()").value(4))
                .andExpect(jsonPath("$.issues[?(@.code == 'SERVICE_UNREACHABLE')].hint", hasItem(containsString("export"))))
                .andExpect(jsonPath("$.links[?(@.fromService == 'scoring-service' && @.toService == 'product-catalog-service')]").isNotEmpty());
        mvc.perform(get("/api/descriptors/product-catalog-service")).andExpect(status().isOk())
                .andExpect(jsonPath("$.service.name").value("product-catalog-service"));

        copy("notification-service.json", "notification-service.json");
        mvc.perform(post("/api/refresh")).andExpect(status().isOk())
                .andExpect(jsonPath("$.servicesConfigured").value(5))
                .andExpect(jsonPath("$.servicesUp").value(4));
        mvc.perform(get("/api/graph"))
                .andExpect(jsonPath("$.services[4].name").value("notification-service"))
                .andExpect(jsonPath("$.services[*].name", not(hasItem("notes"))));
    }
}
