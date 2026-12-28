package com.example.payments.domain;

import com.example.payments.exception.FatalPaymentException;
import com.example.payments.messaging.PaymentInitiatedEvent;
import com.example.payments.persistence.PaymentEntity;
import com.example.payments.persistence.PaymentRepository;
import com.example.payments.persistence.ProcessedEventEntity;
import com.example.payments.persistence.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentStateService {

    private static final Logger log = LoggerFactory.getLogger(PaymentStateService.class);

    private final PaymentRepository paymentRepository;
    private final ProcessedEventRepository processedEventRepository;

    public PaymentStateService(
            PaymentRepository paymentRepository,
            ProcessedEventRepository processedEventRepository
    ) {
        this.paymentRepository = paymentRepository;
        this.processedEventRepository = processedEventRepository;
    }

    @Transactional(readOnly = true)
    public boolean alreadyProcessed(UUID eventId) {
        return processedEventRepository.existsByEventId(eventId);
    }

    @Transactional(readOnly = true)
    public PaymentEntity requirePayment(UUID paymentId, UUID eventId) {
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> new FatalPaymentException("Payment not found for event " + eventId));
    }

    @Transactional
    public void markProcessing(UUID paymentId) {
        PaymentEntity payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new FatalPaymentException("Payment not found: " + paymentId));
        if (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.PROCESSING) {
            payment.markProcessing(Instant.now());
            paymentRepository.save(payment);
        }
    }

    /**
     * Completes the payment and records the event id in the same transaction.
     * The unique constraint on {@code processed_events.event_id} is the last line of defense
     * against concurrent duplicate deliveries.
     */
    @Transactional
    public boolean completeIfNew(PaymentInitiatedEvent event) {
        if (processedEventRepository.existsByEventId(event.eventId())) {
            log.info("Skipping duplicate PaymentInitiatedEvent eventId={}", event.eventId());
            return false;
        }

        PaymentEntity payment = paymentRepository.findById(event.paymentId())
                .orElseThrow(() -> new FatalPaymentException("Payment not found for event " + event.eventId()));

        if (payment.getStatus() == PaymentStatus.COMPLETED || payment.getStatus() == PaymentStatus.FAILED) {
            recordProcessed(event);
            return false;
        }

        payment.markCompleted(Instant.now());
        paymentRepository.save(payment);
        recordProcessed(event);
        return true;
    }

    @Transactional
    public void recordProcessedQuietly(PaymentInitiatedEvent event) {
        if (processedEventRepository.existsByEventId(event.eventId())) {
            return;
        }
        try {
            recordProcessed(event);
        } catch (DataIntegrityViolationException ex) {
            log.info("Processed-event unique constraint hit for eventId={}", event.eventId());
        }
    }

    private void recordProcessed(PaymentInitiatedEvent event) {
        processedEventRepository.saveAndFlush(new ProcessedEventEntity(
                UUID.randomUUID(),
                event.eventId(),
                event.paymentId(),
                Instant.now()
        ));
    }
}
