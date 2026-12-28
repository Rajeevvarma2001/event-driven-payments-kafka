package com.example.payments.messaging;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentCompletedEvent(
        UUID eventId,
        UUID paymentId,
        String idempotencyKey,
        BigDecimal amount,
        String currency,
        Instant occurredAt
) {
}
