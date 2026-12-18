package com.demo.cards.enrichment.config;

import com.demo.cards.enrichment.kafka.KafkaTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.support.converter.JsonMessageConverter;
import org.springframework.kafka.support.converter.RecordMessageConverter;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic applicationEnrichedTopic() {
        return TopicBuilder.name(KafkaTopics.APPLICATION_ENRICHED).partitions(1).replicas(1).build();
    }

    @Bean
    RecordMessageConverter messageConverter() {
        return new JsonMessageConverter();
    }
}
