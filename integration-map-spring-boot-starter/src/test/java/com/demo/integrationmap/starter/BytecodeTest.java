package com.demo.integrationmap.starter;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;

import static com.demo.integrationmap.starter.DescriptorAssertions.idsStartingWith;
import static com.demo.integrationmap.starter.DescriptorAssertions.op;
import static com.demo.integrationmap.starter.DescriptorAssertions.texts;
import static com.demo.integrationmap.starter.DescriptorAssertions.warnings;
import static org.assertj.core.api.Assertions.assertThat;

/** Milestone 3: KAFKA_OUT (every topic-resolution style), SCHEDULED and triggers. */
@FixtureTest
class BytecodeTest {

    @Autowired
    DescriptorHolder holder;

    JsonNode d;

    @BeforeEach
    void load() throws Exception {
        d = holder.await(Duration.ofSeconds(30));
    }

    private void assertSend(String id, String topic, String resolvedBy, String topicSource, String payloadSchema) {
        JsonNode send = op(d, id);
        assertThat(send.get("kind").asText()).isEqualTo("KAFKA_OUT");
        assertThat(send.get("kafka").get("topic").asText()).isEqualTo(topic);
        assertThat(send.get("kafka").get("resolvedBy").asText()).isEqualTo(resolvedBy);
        if (topicSource == null) {
            assertThat(send.get("kafka").has("topicSource")).as("topicSource of " + id).isFalse();
        } else {
            assertThat(send.get("kafka").get("topicSource").asText()).isEqualTo(topicSource);
        }
        if (payloadSchema != null) {
            assertThat(send.get("payload").get("schema").asText()).as("payload of " + id).isEqualTo(payloadSchema);
        }
        assertThat(send.get("location").asText()).matches(".+#.+:\\d+");
    }

    @Test
    void valueFieldAndSeveralSendsInOneMethodAreOneOperation() {
        assertSend("KAFKA_OUT:OrderPublisher#publishCreated:fixture.orders", "fixture.orders", "BEAN_FIELD",
                "${fixture.topics.orders}", "Events.OrderCreatedEvent");
        assertThat(idsStartingWith(d, "KAFKA_OUT:OrderPublisher#")).hasSize(1);
    }

    @Test
    void constructorInjectedValueAndTrivialGetter() {
        assertSend("KAFKA_OUT:CtorPublisher#publish:fixture.payments", "fixture.payments", "BEAN_FIELD",
                "${fixture.topics.ctor}", "Events.PaymentDone");
        assertSend("KAFKA_OUT:CtorPublisher#publishViaGetter:fixture.payments", "fixture.payments", "BEAN_FIELD",
                "${fixture.topics.ctor}", "Events.OrderShipped");
    }

    @Test
    void configurationPropertiesGetterChainsAndRecordAccessors() {
        assertSend("KAFKA_OUT:ConfigPropsPublisher#shipped:fixture.shipped", "fixture.shipped", "CONFIG_PROPERTIES",
                "${fixture.props.topics.shipped}", "Events.OrderShipped");
        assertSend("KAFKA_OUT:ConfigPropsPublisher#refunded:fixture.refunds", "fixture.refunds", "CONFIG_PROPERTIES",
                "${fixture.rec.refund-topic}", "Events.PaymentDone");
    }

    @Test
    void constantsStaticFieldsAndProducerRecords() {
        assertSend("KAFKA_OUT:ConstantPublisher#publishLiteral:fixture.literal", "fixture.literal", "CONSTANT", null, "Events.AuditEvent");
        assertSend("KAFKA_OUT:ConstantPublisher#publishCompileTime:fixture.compile-time", "fixture.compile-time", "CONSTANT", null, "Events.AuditEvent");
        assertSend("KAFKA_OUT:ConstantPublisher#publishStatic:fixture.static", "fixture.static", "STATIC_FIELD", null, "Events.AuditEvent");
        assertSend("KAFKA_OUT:ConstantPublisher#publishRecord:fixture.stock", "fixture.stock", "BEAN_FIELD",
                "${fixture.topics.record}", "Events.StockAdded");
    }

    @Test
    void payloadFallsBackToTheTemplateTypeAndUnknownPayloadIsReported() {
        assertSend("KAFKA_OUT:ConstantPublisher#publishFallback:fixture.fallback", "fixture.fallback", "CONSTANT", null,
                "Events.FallbackEvent");
        JsonNode untyped = op(d, "KAFKA_OUT:ConstantPublisher#publishFallback:fixture.untyped");
        assertThat(untyped.get("payload").get("unknown").asBoolean()).isTrue();
        assertThat(warnings(d, "UNKNOWN_PAYLOAD")).anySatisfy(w -> {
            assertThat(w.get("operation").asText()).isEqualTo("KAFKA_OUT:ConstantPublisher#publishFallback:fixture.untyped");
            assertThat(w.get("severity").asText()).isEqualTo("INFO");
        });
    }

    @Test
    void unresolvableSendsBecomeWarningsWithLocationAndHint() {
        List<String> concatenated = idsStartingWith(d, "KAFKA_OUT:DynamicPublisher#concatenated:unresolved-");
        List<String> fromParameter = idsStartingWith(d, "KAFKA_OUT:DynamicPublisher#fromParameter:unresolved-");
        assertThat(concatenated).hasSize(1);
        assertThat(fromParameter).hasSize(1);
        JsonNode send = op(d, concatenated.get(0));
        assertThat(send.get("kafka").get("resolvedBy").asText()).isEqualTo("UNRESOLVED");
        assertThat(send.get("kafka").has("topic")).isFalse();
        assertThat(send.get("payload").get("schema").asText()).isEqualTo("Events.AuditEvent");

        List<JsonNode> unresolved = warnings(d, "UNRESOLVED_TOPIC");
        assertThat(unresolved).hasSize(2);
        assertThat(unresolved).anySatisfy(w -> {
            assertThat(w.get("operation").asText()).isEqualTo(concatenated.get(0));
            assertThat(w.get("severity").asText()).isEqualTo("WARN");
            assertThat(w.get("location").asText()).matches("com\\.acme\\.fixture\\.kafka\\.DynamicPublisher#concatenated:\\d+");
            assertThat(w.get("message").asText()).contains("string concatenation").contains("@IntegrationInfo(topic = \"...\")");
        });
        assertThat(unresolved).anySatisfy(w -> assertThat(w.get("message").asText()).contains("method parameter"));
    }

    @Test
    void annotationFillsTheGapAndCodeWinsOnMismatch() {
        assertSend("KAFKA_OUT:DynamicPublisher#declared:fixture.declared", "fixture.declared", "ANNOTATION",
                "${fixture.topics.declared}", "Events.AuditEvent");
        assertThat(op(d, "KAFKA_OUT:DynamicPublisher#declared:fixture.declared").get("description").asText())
                .isEqualTo("Sends to a declared topic");
        assertSend("KAFKA_OUT:DynamicPublisher#mismatched:fixture.real", "fixture.real", "CONSTANT", null, "Events.AuditEvent");
        assertThat(warnings(d, "ANNOTATION_MISMATCH")).singleElement().satisfies(w -> {
            assertThat(w.get("operation").asText()).isEqualTo("KAFKA_OUT:DynamicPublisher#mismatched:fixture.real");
            assertThat(w.get("message").asText()).contains("fixture.something-else").contains("fixture.real");
        });
    }

    @Test
    void sendsInLambdasAndAnonymousClasses() {
        assertSend("KAFKA_OUT:LambdaPublisher#publishLater:fixture.returns", "fixture.returns", "BEAN_FIELD",
                "${fixture.topics.returns}", "Events.OrderShipped");
        assertSend("KAFKA_OUT:LambdaPublisher$1#run:fixture.returns", "fixture.returns", "BEAN_FIELD",
                "${fixture.topics.returns}", "Events.AuditEvent");
        assertSend("KAFKA_OUT:LambdaPublisher$1#run:fixture.anonymous", "fixture.anonymous", "CONSTANT", null, "Events.AuditEvent");
    }

    @Test
    void scheduledJobs() {
        JsonNode nightly = op(d, "SCHEDULED:NightlyJob#nightly");
        assertThat(nightly.get("schedule").get("cron").asText()).isEqualTo("0 0 3 * * *");
        assertThat(nightly.get("schedule").get("source").asText()).isEqualTo("${fixture.job.cron}");
        assertThat(nightly.get("description").asText()).isEqualTo("Ships yesterday's orders");

        JsonNode poll = op(d, "SCHEDULED:NightlyJob#poll");
        assertThat(poll.get("schedule").get("fixedDelay").asText()).isEqualTo("PT30S");
        assertThat(poll.get("schedule").get("source").asText()).isEqualTo("${fixture.poll:PT30S}");
        assertThat(poll.get("schedule").get("initialDelay").asText()).isEqualTo("PT1H");

        assertThat(op(d, "SCHEDULED:NightlyJob#tick").get("schedule").get("fixedRate").asText()).isEqualTo("PT5S");
    }

    @Test
    void triggersInCodeOrderThroughServicesAndSharedClients() {
        JsonNode create = op(d, "REST_IN:POST /ctx/api/orders");
        assertThat(texts(create.get("triggers"))).containsExactly(
                "REST_OUT:CatalogClient#item",
                "REST_OUT:PricingClient#price",
                "KAFKA_OUT:OrderPublisher#publishCreated:fixture.orders");
        assertThat(create.get("triggersComplete").asBoolean()).isTrue();
    }

    @Test
    void triggersThroughInterfaceImplementationsAndLambdas() {
        JsonNode register = op(d, "REST_IN:POST /ctx/api/returns/{orderId}");
        assertThat(texts(register.get("triggers"))).containsExactly("KAFKA_OUT:LambdaPublisher#publishLater:fixture.returns");
    }

    @Test
    void triggersThroughAnonymousClasses() {
        JsonNode payment = op(d, "KAFKA_IN:OrderEventsListener#onPayment");
        assertThat(texts(payment.get("triggers"))).containsExactly(
                "KAFKA_OUT:LambdaPublisher$1#run:fixture.returns",
                "KAFKA_OUT:LambdaPublisher$1#run:fixture.anonymous");
    }

    @Test
    void scheduledJobsHaveTriggers() {
        assertThat(texts(op(d, "SCHEDULED:NightlyJob#nightly").get("triggers"))).containsExactly(
                "REST_OUT:CatalogClient#find(String)",
                "KAFKA_OUT:ConfigPropsPublisher#shipped:fixture.shipped");
        assertThat(texts(op(d, "KAFKA_IN:InventoryHandlers#onAdded").get("triggers"))).isEmpty();
        assertThat(op(d, "KAFKA_IN:InventoryHandlers#onAdded").get("triggersComplete").asBoolean()).isTrue();
    }

    @Test
    void depthLimitMarksTriggersIncomplete() {
        JsonNode deep = op(d, "REST_IN:POST /ctx/internal/deep");
        assertThat(deep.get("triggersComplete").asBoolean()).isFalse();
        assertThat(warnings(d, "TRIGGERS_INCOMPLETE")).anySatisfy(w -> {
            assertThat(w.get("operation").asText()).isEqualTo("REST_IN:POST /ctx/internal/deep");
            assertThat(w.get("severity").asText()).isEqualTo("INFO");
        });
    }
}
