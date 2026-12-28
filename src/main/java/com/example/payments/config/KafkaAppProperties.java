package com.example.payments.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.kafka")
public record KafkaAppProperties(
        Topics topics,
        ConsumerGroups consumerGroups,
        Retry retry
) {

    public record Topics(String initiated, String initiatedDlt, String completed) {
    }

    public record ConsumerGroups(String processor, String dlt, String completed) {
    }

    public record Retry(long intervalMs, double multiplier, long maxIntervalMs, int maxAttempts) {
    }
}
