package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;

import static com.demo.integrationmap.starter.DescriptorAssertions.idsStartingWith;
import static com.demo.integrationmap.starter.DescriptorAssertions.op;
import static com.demo.integrationmap.starter.DescriptorAssertions.param;
import static com.demo.integrationmap.starter.DescriptorAssertions.texts;
import static com.demo.integrationmap.starter.DescriptorAssertions.warnings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Milestone 2: REST_IN, REST_OUT, KAFKA_IN and schemas. */
@FixtureTest
class CollectTest {

    @Autowired
    DescriptorHolder holder;

    @Autowired
    WebApplicationContext context;

    JsonNode d;

    @BeforeEach
    void load() throws Exception {
        d = holder.await(Duration.ofSeconds(30));
    }

    @Test
    void serviceInfo() {
        JsonNode service = d.get("service");
        assertThat(service.get("name").asText()).isEqualTo("fixture-service");
        assertThat(service.get("team").asText()).isEqualTo("Fixture Team");
        assertThat(service.get("description").asText()).isEqualTo("Fixture service");
        assertThat(service.get("contextPath").asText()).isEqualTo("/ctx");
        assertThat(service.get("libraryVersion").asText()).isEqualTo("0.1.0");
        assertThat(d.get("formatVersion").asInt()).isEqualTo(1);
    }

    @Test
    void endpointServesTheDescriptor() throws Exception {
        // built by hand: the MockMvc auto-configuration lives in different packages in Spring Boot 3 and 4
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String body = mvc.perform(get("/actuator/integrations").accept("application/json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service.name").value("fixture-service"))
                .andExpect(jsonPath("$.operations").isArray())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        // the same JSON as the scan built, Cyrillic warnings included (UTF-8 end to end)
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThat(json.readTree(body)).isEqualTo(json.readTree(d.toString()));
        assertThat(body).contains("Топик");
        // kept for comparing what the Spring Boot 3 and Spring Boot 4 builds of the starter produce
        java.nio.file.Files.writeString(java.nio.file.Path.of("target", "fixture-descriptor.json"), body);
    }

    @Test
    void controllersWithContextPathAndUnwrappedBodies() {
        JsonNode create = op(d, "REST_IN:POST /ctx/api/orders");
        assertThat(create.get("http").get("path").asText()).isEqualTo("/ctx/api/orders");
        assertThat(create.get("description").asText()).isEqualTo("Create an order");
        assertThat(create.get("request").get("schema").asText()).isEqualTo("CreateOrder");
        // ResponseEntity<OrderCreated> is unwrapped
        assertThat(create.get("response").get("schema").asText()).isEqualTo("OrderCreated");
        assertThat(create.get("handler").asText()).isEqualTo("com.acme.fixture.web.OrderController#create");

        JsonNode view = op(d, "REST_IN:GET /ctx/api/orders/{orderId}");
        assertThat(param(view, "orderId").get("in").asText()).isEqualTo("path");
        assertThat(param(view, "orderId").get("required").asBoolean()).isTrue();
        assertThat(param(view, "expand").get("in").asText()).isEqualTo("query");
        assertThat(param(view, "expand").get("required").asBoolean()).isFalse();
        assertThat(param(view, "X-Trace").get("in").asText()).isEqualTo("header");
        // Optional<OrderView> is unwrapped
        assertThat(view.get("response").get("schema").asText()).isEqualTo("OrderView");
        assertThat(view.has("description")).isFalse();

        // several paths become several operations; String bodies are unknown
        assertThat(idsStartingWith(d, "REST_IN:GET /ctx/api/orders/legacy"))
                .containsExactlyInAnyOrder("REST_IN:GET /ctx/api/orders/legacy/a", "REST_IN:GET /ctx/api/orders/legacy/b");
        assertThat(op(d, "REST_IN:GET /ctx/api/orders/legacy/a").get("response").get("unknown").asBoolean()).isTrue();
    }

    @Test
    void annotationsOnSharedApiInterfacesCount() {
        JsonNode register = op(d, "REST_IN:POST /ctx/api/returns/{orderId}");
        assertThat(register.get("description").asText()).isEqualTo("Register a return");
        assertThat(param(register, "orderId").get("in").asText()).isEqualTo("path");
        assertThat(register.get("request").get("schema").asText()).isEqualTo("ReturnRequest");
        assertThat(register.get("handler").asText()).isEqualTo("com.acme.fixture.web.ReturnsController#register");
    }

    @Test
    void technicalEndpointsAndNoFrameworkEndpoints() {
        JsonNode evict = op(d, "REST_IN:POST /ctx/internal/admin/evict");
        assertThat(evict.get("technical").asBoolean()).isTrue();
        assertThat(evict.get("description").asText()).isEqualTo("Evict caches");
        assertThat(idsStartingWith(d, "REST_IN:")).noneMatch(id -> id.contains("actuator") || id.contains("api-docs") || id.contains("/error"));
    }

    @Test
    void feignClientWithPlaceholderUrlAndPathAttribute() {
        JsonNode item = op(d, "REST_OUT:CatalogClient#item");
        JsonNode client = item.get("client");
        assertThat(client.get("name").asText()).isEqualTo("catalog");
        assertThat(client.get("url").asText()).isEqualTo("http://catalog-service:8080");
        assertThat(client.get("urlSource").asText()).isEqualTo("${fixture.catalog.url}");
        assertThat(client.get("path").asText()).isEqualTo("/api/v2");
        assertThat(item.get("http").get("method").asText()).isEqualTo("GET");
        assertThat(item.get("http").get("path").asText()).isEqualTo("/items/{sku}");
        assertThat(param(item, "sku").get("in").asText()).isEqualTo("path");
        // ResponseEntity<ItemDto> is unwrapped
        assertThat(item.get("response").get("schema").asText()).isEqualTo("ItemDto");
        assertThat(item.get("description").asText()).isEqualTo("Reads one item");
    }

    @Test
    void feignBodyFromSingleUnannotatedParameterAndListResponse() {
        JsonNode search = op(d, "REST_OUT:CatalogClient#search");
        assertThat(search.get("http").get("method").asText()).isEqualTo("POST");
        assertThat(search.get("request").get("schema").asText()).isEqualTo("ItemQuery");
        JsonNode inline = search.get("response").get("inline");
        assertThat(inline.get("type").asText()).isEqualTo("array");
        assertThat(inline.get("items").get("$ref").asText()).isEqualTo("#/components/schemas/ItemDto");
        // description falls back to @IntegrationInfo on the interface
        assertThat(search.get("description").asText()).isEqualTo("Catalog of items");
    }

    @Test
    void overloadedFeignMethodsGetParameterTypes() {
        assertThat(idsStartingWith(d, "REST_OUT:CatalogClient#find"))
                .containsExactlyInAnyOrder("REST_OUT:CatalogClient#find(String)", "REST_OUT:CatalogClient#find(String,int)");
        assertThat(param(op(d, "REST_OUT:CatalogClient#find(String,int)"), "page").get("required").asBoolean()).isFalse();
    }

    @Test
    void sharedClientLibraryWithInheritedMethodsAndConfigUrl() {
        JsonNode price = op(d, "REST_OUT:PricingClient#price");
        assertThat(price.get("client").get("url").asText()).isEqualTo("http://pricing-service:8080/prices-api");
        assertThat(price.get("client").get("urlSource").asText()).isEqualTo("${spring.cloud.openfeign.client.config.pricing.url}");
        assertThat(price.get("http").get("path").asText()).isEqualTo("/prices/{sku}");
        assertThat(price.get("response").get("schema").asText()).isEqualTo("PriceDto");
    }

    @Test
    void unresolvedUrlIsAWarning() {
        JsonNode ghost = op(d, "REST_OUT:GhostClient#delete");
        assertThat(ghost.get("client").get("url").asText()).contains("${fixture.ghost.url}");
        assertThat(warnings(d, "UNRESOLVED_URL"))
                .anySatisfy(w -> {
                    assertThat(w.get("operation").asText()).isEqualTo("REST_OUT:GhostClient#delete");
                    assertThat(w.get("severity").asText()).isEqualTo("WARN");
                });
    }

    @Test
    void listenersWithPlaceholdersPayloadAndHeaders() {
        JsonNode payment = op(d, "KAFKA_IN:OrderEventsListener#onPayment");
        assertThat(texts(payment.get("kafka").get("topics"))).containsExactly("fixture.payments");
        assertThat(texts(payment.get("kafka").get("topicsSource"))).containsExactly("${fixture.listen.topic}");
        assertThat(payment.get("kafka").get("groupId").asText()).isEqualTo("billing");
        // @Payload wins over the header that comes first
        assertThat(payment.get("payload").get("schema").asText()).isEqualTo("Events.PaymentDone");
    }

    @Test
    void consumerRecordIsUnwrappedAndIdIsTheGroup() {
        JsonNode shipped = op(d, "KAFKA_IN:OrderEventsListener#onShipped");
        assertThat(texts(shipped.get("kafka").get("topics"))).containsExactly("fixture.shipped");
        assertThat(shipped.get("kafka").get("groupId").asText()).isEqualTo("shipping-listener");
        assertThat(shipped.get("payload").get("schema").asText()).isEqualTo("Events.OrderShipped");
    }

    @Test
    void topicPatternAndStringPayload() {
        JsonNode audit = op(d, "KAFKA_IN:OrderEventsListener#onAudit");
        assertThat(audit.get("kafka").get("topicPattern").asText()).isEqualTo("fixture\\.audit\\..*");
        assertThat(audit.get("kafka").get("groupId").asText()).isEqualTo("fixture-group");
        assertThat(audit.get("payload").get("unknown").asBoolean()).isTrue();
        assertThat(warnings(d, "UNKNOWN_PAYLOAD")).anySatisfy(w ->
                assertThat(w.get("operation").asText()).isEqualTo("KAFKA_IN:OrderEventsListener#onAudit"));
    }

    @Test
    void spelTopicsAndBatchPayload() {
        JsonNode alpha = op(d, "KAFKA_IN:OrderEventsListener#onAlpha");
        assertThat(texts(alpha.get("kafka").get("topics"))).containsExactly("fixture.alpha", "fixture.beta");
        assertThat(alpha.get("kafka").get("groupId").asText()).isEqualTo("alpha-group");
        assertThat(alpha.get("payload").get("schema").asText()).isEqualTo("Events.AlphaEvent");
    }

    @Test
    void classLevelListenerWithHandlers() {
        assertThat(idsStartingWith(d, "KAFKA_IN:InventoryHandlers"))
                .containsExactlyInAnyOrder("KAFKA_IN:InventoryHandlers#onAdded", "KAFKA_IN:InventoryHandlers#onRemoved");
        JsonNode added = op(d, "KAFKA_IN:InventoryHandlers#onAdded");
        assertThat(texts(added.get("kafka").get("topics"))).containsExactly("fixture.inventory");
        assertThat(added.get("kafka").get("groupId").asText()).isEqualTo("inventory");
        assertThat(added.get("payload").get("schema").asText()).isEqualTo("Events.StockAdded");
    }

    @Test
    void schemasCarryBeanValidationAndSchemaAnnotations() {
        JsonNode order = d.get("schemas").get("CreateOrder");
        assertThat(order.get("description").asText()).isEqualTo("A new order");
        assertThat(texts(order.get("required"))).contains("sku", "quantity", "status");
        JsonNode props = order.get("properties");
        assertThat(props.get("sku").get("maxLength").asInt()).isEqualTo(20);
        assertThat(props.get("sku").get("description").asText()).isEqualTo("Stock keeping unit");
        assertThat(props.get("sku").get("example").asText()).isEqualTo("SKU-1");
        assertThat(props.get("quantity").get("minimum").asInt()).isEqualTo(1);
        assertThat(props.get("quantity").get("maximum").asInt()).isEqualTo(100);
        assertThat(props.get("price").get("minimum").asDouble()).isEqualTo(0.0);
        assertThat(props.get("price").get("exclusiveMinimum").asBoolean()).isTrue();
        assertThat(props.get("email").get("pattern").asText()).isEqualTo("^[^@]+@[^@]+$");
        assertThat(texts(props.get("status").get("enum"))).containsExactly("NEW", "PAID", "SHIPPED");
        assertThat(props.get("lines").get("minItems").asInt()).isEqualTo(1);
        assertThat(props.get("lines").get("maxItems").asInt()).isEqualTo(5);
        assertThat(props.get("lines").get("items").get("$ref").asText()).isEqualTo("#/components/schemas/CreateOrder.OrderLine");
        assertThat(d.get("schemas").has("CreateOrder.OrderLine")).isTrue();
        // swagger internals never leak
        assertThat(order.toString()).doesNotContain("exampleSetFlag");
    }

    @Test
    void noScanFailures() {
        assertThat(warnings(d, "SCAN_FAILED")).isEmpty();
    }
}
