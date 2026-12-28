package com.example.payments.api.dto;

import com.example.payments.persistence.DeadLetterEventEntity;

import java.time.Instant;
import java.util.UUID;

public record DeadLetterResponse(
        UUID id,
        UUID eventId,
        UUID paymentId,
        String sourceTopic,
        int partitionId,
        long recordOffset,
        String payload,
        String exceptionClass,
        String exceptionMessage,
        Instant failedAt
) {

    public static DeadLetterResponse from(DeadLetterEventEntity entity) {
        return new DeadLetterResponse(
                entity.getId(),
                entity.getEventId(),
                entity.getPaymentId(),
                entity.getSourceTopic(),
                entity.getPartitionId(),
                entity.getRecordOffset(),
                entity.getPayload(),
                entity.getExceptionClass(),
                entity.getExceptionMessage(),
                entity.getFailedAt()
        );
    }
}
