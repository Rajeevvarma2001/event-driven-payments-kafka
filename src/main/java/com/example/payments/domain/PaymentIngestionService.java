package com.example.payments.domain;

import com.example.payments.api.dto.CreatePaymentRequest;
import com.example.payments.exception.InvalidPaymentRequestException;
import com.example.payments.exception.PaymentNotFoundException;
import com.example.payments.messaging.PaymentEventPublisher;
import com.example.payments.persistence.PaymentEntity;
import com.example.payments.persistence.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class PaymentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(PaymentIngestionService.class);

    private final PaymentRepository paymentRepository;
    private final PaymentEventPublisher eventPublisher;

    public PaymentIngestionService(PaymentRepository paymentRepository, PaymentEventPublisher eventPublisher) {
        this.paymentRepository = paymentRepository;
        this.eventPublisher = eventPublisher;
    }

    public CreatePaymentResult create(String idempotencyKey, CreatePaymentRequest request) {
        validate(request);

        return paymentRepository.findByIdempotencyKey(idempotencyKey)
                .map(existing -> {
                    MDC.put("paymentId", existing.getId().toString());
                    log.info("Idempotent replay for key={}", idempotencyKey);
                    return new CreatePaymentResult(existing, false);
                })
                .orElseGet(() -> persistAndPublish(idempotencyKey, request));
    }

    @Transactional(readOnly = true)
    public PaymentEntity getById(UUID paymentId) {
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    private CreatePaymentResult persistAndPublish(String idempotencyKey, CreatePaymentRequest request) {
        PaymentEntity payment = new PaymentEntity(
                UUID.randomUUID(),
                idempotencyKey,
                request.fromAccount().trim(),
                request.toAccount().trim(),
                request.amount(),
                request.currency(),
                request.simulateFailure(),
                Instant.now()
        );

        try {
            PaymentEntity saved = paymentRepository.saveAndFlush(payment);
            MDC.put("paymentId", saved.getId().toString());
            eventPublisher.publishInitiated(saved);
            log.info("Accepted payment paymentId={} status={}", saved.getId(), saved.getStatus());
            return new CreatePaymentResult(saved, true);
        } catch (DataIntegrityViolationException ex) {
            PaymentEntity existing = paymentRepository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> ex);
            MDC.put("paymentId", existing.getId().toString());
            log.info("Concurrent idempotent replay for key={}", idempotencyKey);
            return new CreatePaymentResult(existing, false);
        }
    }

    private void validate(CreatePaymentRequest request) {
        if (request.fromAccount().trim().equalsIgnoreCase(request.toAccount().trim())) {
            throw new InvalidPaymentRequestException("fromAccount and toAccount must be different");
        }
    }
}
