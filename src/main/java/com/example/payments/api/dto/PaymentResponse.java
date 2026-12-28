package com.example.payments.api.dto;

import com.example.payments.domain.PaymentStatus;
import com.example.payments.domain.SimulateFailureMode;
import com.example.payments.persistence.PaymentEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        String idempotencyKey,
        String fromAccount,
        String toAccount,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        SimulateFailureMode simulateFailure,
        String failureReason,
        Instant createdAt,
        Instant updatedAt
) {

    public static PaymentResponse from(PaymentEntity payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getIdempotencyKey(),
                payment.getFromAccount(),
                payment.getToAccount(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getSimulateFailure(),
                payment.getFailureReason(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}
