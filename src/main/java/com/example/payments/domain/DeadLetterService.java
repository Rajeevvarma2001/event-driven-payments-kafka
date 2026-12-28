package com.example.payments.domain;

import com.example.payments.messaging.PaymentInitiatedEvent;
import com.example.payments.persistence.DeadLetterEventEntity;
import com.example.payments.persistence.DeadLetterEventRepository;
import com.example.payments.persistence.PaymentEntity;
import com.example.payments.persistence.PaymentRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DeadLetterService {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterService.class);

    private final DeadLetterEventRepository deadLetterEventRepository;
    private final PaymentRepository paymentRepository;
    private final ObjectMapper objectMapper;

    public DeadLetterService(
            DeadLetterEventRepository deadLetterEventRepository,
            PaymentRepository paymentRepository,
            ObjectMapper objectMapper
    ) {
        this.deadLetterEventRepository = deadLetterEventRepository;
        this.paymentRepository = paymentRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void persistAndFailPayment(
            PaymentInitiatedEvent event,
            String sourceTopic,
            int partitionId,
            long recordOffset,
            String exceptionClass,
            String exceptionMessage
    ) {
        if (deadLetterEventRepository.existsBySourceTopicAndPartitionIdAndRecordOffset(sourceTopic, partitionId, recordOffset)) {
            log.info("Dead-letter already persisted topic={} partition={} offset={}", sourceTopic, partitionId, recordOffset);
            failPaymentIfPresent(event, exceptionMessage);
            return;
        }

        DeadLetterEventEntity entity = new DeadLetterEventEntity(
                UUID.randomUUID(),
                event != null ? event.eventId() : null,
                event != null ? event.paymentId() : null,
                sourceTopic,
                partitionId,
                recordOffset,
                serialize(event),
                exceptionClass,
                exceptionMessage,
                Instant.now()
        );
        deadLetterEventRepository.save(entity);
        failPaymentIfPresent(event, exceptionMessage);
        log.warn("Persisted dead-letter eventId={} paymentId={} reason={}",
                entity.getEventId(), entity.getPaymentId(), exceptionMessage);
    }

    @Transactional(readOnly = true)
    public List<DeadLetterEventEntity> latest() {
        return deadLetterEventRepository.findTop50ByOrderByFailedAtDesc();
    }

    private void failPaymentIfPresent(PaymentInitiatedEvent event, String exceptionMessage) {
        if (event == null || event.paymentId() == null) {
            return;
        }
        paymentRepository.findById(event.paymentId()).ifPresent(payment -> {
            if (payment.getStatus() != PaymentStatus.COMPLETED) {
                payment.markFailed(truncate(exceptionMessage), Instant.now());
                paymentRepository.save(payment);
            }
        });
    }

    private String serialize(PaymentInitiatedEvent event) {
        if (event == null) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            return "{\"paymentId\":\"" + event.paymentId() + "\"}";
        }
    }

    private String truncate(String message) {
        if (message == null) {
            return "Dead-lettered";
        }
        return message.length() <= 512 ? message : message.substring(0, 512);
    }
}
