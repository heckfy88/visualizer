package com.demo.cards.scoring.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic decisionMadeTopic(ScoringTopicsProperties topics) {
        return TopicBuilder.name(topics.getDecisionMade()).partitions(1).replicas(1).build();
    }
}
