package com.example.payments.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dead_letter_events")
public class DeadLetterEventEntity {

    @Id
    private UUID id;

    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "source_topic", nullable = false)
    private String sourceTopic;

    @Column(name = "partition_id", nullable = false)
    private int partitionId;

    @Column(name = "record_offset", nullable = false)
    private long recordOffset;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(nullable = false)
    private String payload;

    @Column(name = "exception_class")
    private String exceptionClass;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "exception_message")
    private String exceptionMessage;

    @Column(name = "failed_at", nullable = false)
    private Instant failedAt;

    protected DeadLetterEventEntity() {
    }

    public DeadLetterEventEntity(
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
        this.id = id;
        this.eventId = eventId;
        this.paymentId = paymentId;
        this.sourceTopic = sourceTopic;
        this.partitionId = partitionId;
        this.recordOffset = recordOffset;
        this.payload = payload;
        this.exceptionClass = exceptionClass;
        this.exceptionMessage = exceptionMessage;
        this.failedAt = failedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public String getSourceTopic() {
        return sourceTopic;
    }

    public int getPartitionId() {
        return partitionId;
    }

    public long getRecordOffset() {
        return recordOffset;
    }

    public String getPayload() {
        return payload;
    }

    public String getExceptionClass() {
        return exceptionClass;
    }

    public String getExceptionMessage() {
        return exceptionMessage;
    }

    public Instant getFailedAt() {
        return failedAt;
    }
}
