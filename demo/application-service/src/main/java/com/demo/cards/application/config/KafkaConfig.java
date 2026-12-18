package com.demo.cards.application.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.support.converter.JsonMessageConverter;
import org.springframework.kafka.support.converter.RecordMessageConverter;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic applicationSubmittedTopic(@Value("${app.kafka.topics.application-submitted}") String name) {
        return TopicBuilder.name(name).partitions(1).replicas(1).build();
    }

    /** Listener parameter types drive JSON conversion. */
    @Bean
    RecordMessageConverter messageConverter() {
        return new JsonMessageConverter();
    }
}
