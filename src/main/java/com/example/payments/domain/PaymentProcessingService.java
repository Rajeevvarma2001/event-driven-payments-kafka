package com.example.payments.domain;

import com.example.payments.exception.FatalPaymentException;
import com.example.payments.exception.TransientPaymentException;
import com.example.payments.messaging.PaymentEventPublisher;
import com.example.payments.messaging.PaymentInitiatedEvent;
import com.example.payments.persistence.PaymentEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class PaymentProcessingService {

    private static final Logger log = LoggerFactory.getLogger(PaymentProcessingService.class);

    private final PaymentStateService paymentStateService;
    private final PaymentEventPublisher eventPublisher;

    public PaymentProcessingService(PaymentStateService paymentStateService, PaymentEventPublisher eventPublisher) {
        this.paymentStateService = paymentStateService;
        this.eventPublisher = eventPublisher;
    }

    public void process(PaymentInitiatedEvent event) {
        if (paymentStateService.alreadyProcessed(event.eventId())) {
            log.info("Skipping duplicate PaymentInitiatedEvent eventId={}", event.eventId());
            return;
        }

        PaymentEntity payment = paymentStateService.requirePayment(event.paymentId(), event.eventId());

        if (payment.getStatus() == PaymentStatus.COMPLETED || payment.getStatus() == PaymentStatus.FAILED) {
            paymentStateService.recordProcessedQuietly(event);
            log.info("Payment already terminal status={} paymentId={}", payment.getStatus(), payment.getId());
            return;
        }

        paymentStateService.markProcessing(payment.getId());
        applySimulatedFailure(payment);

        try {
            boolean completed = paymentStateService.completeIfNew(event);
            if (completed) {
                PaymentEntity completedPayment = paymentStateService.requirePayment(event.paymentId(), event.eventId());
                eventPublisher.publishCompleted(completedPayment);
                log.info("Payment completed paymentId={}", completedPayment.getId());
            }
        } catch (DataIntegrityViolationException ex) {
            log.info("Concurrent duplicate skipped for eventId={}", event.eventId());
        }
    }

    void applySimulatedFailure(PaymentEntity payment) {
        SimulateFailureMode mode = payment.getSimulateFailure();
        if (mode == SimulateFailureMode.TRANSIENT) {
            throw new TransientPaymentException("Simulated gateway timeout for payment " + payment.getId());
        }
        if (mode == SimulateFailureMode.FATAL) {
            throw new FatalPaymentException("Simulated fatal settlement failure for payment " + payment.getId());
        }
    }
}
