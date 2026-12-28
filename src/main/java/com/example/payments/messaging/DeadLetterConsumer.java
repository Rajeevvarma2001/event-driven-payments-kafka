package com.example.payments.messaging;

import com.example.payments.domain.DeadLetterService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

@Component
public class DeadLetterConsumer {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterConsumer.class);

    private final DeadLetterService deadLetterService;

    public DeadLetterConsumer(DeadLetterService deadLetterService) {
        this.deadLetterService = deadLetterService;
    }

    @KafkaListener(
            topics = "${app.kafka.topics.initiated-dlt}",
            groupId = "${app.kafka.consumer-groups.dlt}"
    )
    public void onDeadLetter(ConsumerRecord<String, PaymentInitiatedEvent> record) {
        PaymentInitiatedEvent event = record.value();
        if (event != null) {
            MDC.put("paymentId", String.valueOf(event.paymentId()));
            MDC.put("eventId", String.valueOf(event.eventId()));
        }
        try {
            String originalTopic = headerAsString(record, KafkaHeaders.DLT_ORIGINAL_TOPIC, record.topic());
            int originalPartition = headerAsInt(record, KafkaHeaders.DLT_ORIGINAL_PARTITION, record.partition());
            long originalOffset = headerAsLong(record, KafkaHeaders.DLT_ORIGINAL_OFFSET, record.offset());
            String exceptionClass = headerAsString(record, KafkaHeaders.DLT_EXCEPTION_FQCN, null);
            String exceptionMessage = headerAsString(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE, "Unknown failure");

            log.warn("Received dead-letter paymentId={} topic={} partition={} offset={} error={}",
                    event != null ? event.paymentId() : null,
                    originalTopic,
                    originalPartition,
                    originalOffset,
                    exceptionMessage);

            deadLetterService.persistAndFailPayment(
                    event,
                    originalTopic,
                    originalPartition,
                    originalOffset,
                    exceptionClass,
                    exceptionMessage
            );
        } finally {
            MDC.remove("paymentId");
            MDC.remove("eventId");
        }
    }

    private String headerAsString(ConsumerRecord<?, ?> record, String name, String fallback) {
        Header header = record.headers().lastHeader(name);
        if (header == null || header.value() == null) {
            return fallback;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private int headerAsInt(ConsumerRecord<?, ?> record, String name, int fallback) {
        Header header = record.headers().lastHeader(name);
        if (header == null || header.value() == null) {
            return fallback;
        }
        byte[] value = header.value();
        if (value.length == 4) {
            return ByteBuffer.wrap(value).getInt();
        }
        try {
            return Integer.parseInt(new String(value, StandardCharsets.UTF_8));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private long headerAsLong(ConsumerRecord<?, ?> record, String name, long fallback) {
        Header header = record.headers().lastHeader(name);
        if (header == null || header.value() == null) {
            return fallback;
        }
        byte[] value = header.value();
        if (value.length == 8) {
            return ByteBuffer.wrap(value).getLong();
        }
        try {
            return Long.parseLong(new String(value, StandardCharsets.UTF_8));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
