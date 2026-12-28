package com.example.payments.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    NewTopic paymentsInitiatedTopic(KafkaAppProperties properties) {
        return TopicBuilder.name(properties.topics().initiated()).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic paymentsInitiatedDltTopic(KafkaAppProperties properties) {
        return TopicBuilder.name(properties.topics().initiatedDlt()).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic paymentsCompletedTopic(KafkaAppProperties properties) {
        return TopicBuilder.name(properties.topics().completed()).partitions(3).replicas(1).build();
    }
}
