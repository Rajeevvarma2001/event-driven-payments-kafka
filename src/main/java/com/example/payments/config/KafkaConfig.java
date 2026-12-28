package com.example.payments.config;

import com.example.payments.exception.FatalPaymentException;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.BackOff;

@Configuration
public class KafkaConfig {

    @Bean
    CommonErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, Object> kafkaTemplate,
            KafkaAppProperties properties
    ) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> {
                    String topic = record.topic();
                    String dltTopic = topic.endsWith(".dlt") ? topic : topic + ".dlt";
                    return new TopicPartition(dltTopic, record.partition());
                }
        );

        KafkaAppProperties.Retry retry = properties.retry();
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(Math.max(retry.maxAttempts() - 1, 0));
        backOff.setInitialInterval(retry.intervalMs());
        backOff.setMultiplier(retry.multiplier());
        backOff.setMaxInterval(retry.maxIntervalMs());

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, (BackOff) backOff);
        errorHandler.addNotRetryableExceptions(FatalPaymentException.class, IllegalArgumentException.class);
        errorHandler.setCommitRecovered(true);
        return errorHandler;
    }
}
