package com.acme.fixture.kafka;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fixture.rec")
public record RecordTopicsProperties(String refundTopic) {
}
