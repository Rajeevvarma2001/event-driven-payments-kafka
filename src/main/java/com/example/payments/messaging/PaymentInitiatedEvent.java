package com.example.payments.messaging;

import java.time.Instant;
import java.util.UUID;

public record PaymentInitiatedEvent(
        UUID eventId,
        UUID paymentId,
        String idempotencyKey,
        Instant occurredAt
) {
}
