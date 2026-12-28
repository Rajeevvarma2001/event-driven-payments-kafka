package com.example.payments.messaging;

import com.example.payments.config.KafkaAppProperties;
import com.example.payments.persistence.PaymentEntity;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Component
public class PaymentEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaAppProperties properties;

    public PaymentEventPublisher(KafkaTemplate<String, Object> kafkaTemplate, KafkaAppProperties properties) {
        this.kafkaTemplate = kafkaTemplate;
        this.properties = properties;
    }

    public void publishInitiated(PaymentEntity payment) {
        PaymentInitiatedEvent event = new PaymentInitiatedEvent(
                UUID.randomUUID(),
                payment.getId(),
                payment.getIdempotencyKey(),
                Instant.now()
        );
        send(properties.topics().initiated(), payment.getId().toString(), event, event.eventId());
        log.info("Published PaymentInitiatedEvent eventId={} paymentId={}", event.eventId(), payment.getId());
    }

    public void publishCompleted(PaymentEntity payment) {
        PaymentCompletedEvent event = new PaymentCompletedEvent(
                UUID.randomUUID(),
                payment.getId(),
                payment.getIdempotencyKey(),
                payment.getAmount(),
                payment.getCurrency(),
                Instant.now()
        );
        send(properties.topics().completed(), payment.getId().toString(), event, event.eventId());
        log.info("Published PaymentCompletedEvent eventId={} paymentId={}", event.eventId(), payment.getId());
    }

    private void send(String topic, String key, Object payload, UUID eventId) {
        ProducerRecord<String, Object> record = new ProducerRecord<>(topic, key, payload);
        record.headers().add("eventId", eventId.toString().getBytes(StandardCharsets.UTF_8));
        String correlationId = MDC.get("correlationId");
        if (correlationId != null) {
            record.headers().add("correlationId", correlationId.getBytes(StandardCharsets.UTF_8));
        }
        kafkaTemplate.send(record).join();
    }
}
