package com.demo.cards.account.config;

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
    NewTopic accountOpenedTopic(@Value("${app.kafka.topics.account-opened}") String name) {
        return TopicBuilder.name(name).partitions(1).replicas(1).build();
    }

    @Bean
    NewTopic cardStatusTopic() {
        return TopicBuilder.name("card.status.changed").partitions(1).replicas(1).build();
    }

    @Bean
    RecordMessageConverter messageConverter() {
        return new JsonMessageConverter();
    }
}
