package com.demo.integrationmap.starter;

import com.acme.fixture.FixtureApplication;
import org.springframework.boot.test.context.SpringBootTest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Boots the fixture application once; every test class with this annotation shares the context. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(classes = FixtureApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.application.name=fixture-service",
        "server.servlet.context-path=/ctx",
        "integration-map.enabled=true",
        "integration-map.team=Fixture Team",
        "integration-map.description=Fixture service",
        "integration-map.scan-packages=com.acme.shared",
        "management.endpoints.web.exposure.include=health,integrations",
        "spring.kafka.bootstrap-servers=localhost:9",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.consumer.group-id=fixture-group",
        "spring.cloud.openfeign.client.config.pricing.url=http://pricing-service:8080/prices-api",
        "fixture.catalog.url=http://catalog-service:8080",
        "fixture.topics.orders=fixture.orders",
        "fixture.topics.ctor=fixture.payments",
        "fixture.topics.record=fixture.stock",
        "fixture.topics.returns=fixture.returns",
        "fixture.topics.declared=fixture.declared",
        "fixture.props.topics.shipped=fixture.shipped",
        "fixture.rec.refund-topic=fixture.refunds",
        "fixture.listen.topic=fixture.payments",
        "fixture.spel.topics=fixture.alpha,fixture.beta",
        "fixture.job.cron=0 0 3 * * *"
})
public @interface FixtureTest {
}
