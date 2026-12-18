package com.demo.integrationmap.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Kafka details. Listeners (KAFKA_IN) use {@code topics}, {@code topicPattern}, {@code groupId} and
 * {@code topicsSource}; sends (KAFKA_OUT) use {@code topic}, {@code resolvedBy} and {@code topicSource}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record KafkaInfo(
        List<String> topics,
        String topicPattern,
        String groupId,
        List<String> topicsSource,
        String topicPatternSource,
        String topic,
        ResolvedBy resolvedBy,
        String topicSource) {

    public static KafkaInfo listener(List<String> topics, String topicPattern, String groupId,
                                     List<String> topicsSource, String topicPatternSource) {
        return new KafkaInfo(topics, topicPattern, groupId, topicsSource, topicPatternSource, null, null, null);
    }

    public static KafkaInfo send(String topic, ResolvedBy resolvedBy, String topicSource) {
        return new KafkaInfo(null, null, null, null, null, topic, resolvedBy, topicSource);
    }
}
