CREATE TABLE payments (
    id                  UUID PRIMARY KEY,
    idempotency_key     VARCHAR(128) NOT NULL,
    from_account        VARCHAR(64)  NOT NULL,
    to_account          VARCHAR(64)  NOT NULL,
    amount              NUMERIC(19, 4) NOT NULL,
    currency            VARCHAR(3)   NOT NULL,
    status              VARCHAR(32)  NOT NULL,
    simulate_failure    VARCHAR(16),
    failure_reason      VARCHAR(512),
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT ck_payments_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_payments_status ON payments (status);
CREATE INDEX idx_payments_created_at ON payments (created_at);

CREATE TABLE processed_events (
    id            UUID PRIMARY KEY,
    event_id      UUID NOT NULL,
    payment_id    UUID NOT NULL,
    processed_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_processed_events_event_id UNIQUE (event_id)
);

CREATE INDEX idx_processed_events_payment_id ON processed_events (payment_id);

CREATE TABLE dead_letter_events (
    id                  UUID PRIMARY KEY,
    event_id            UUID,
    payment_id          UUID,
    source_topic        VARCHAR(255) NOT NULL,
    partition_id        INTEGER      NOT NULL,
    record_offset       BIGINT       NOT NULL,
    payload             TEXT         NOT NULL,
    exception_class     VARCHAR(255),
    exception_message   TEXT,
    failed_at           TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_dead_letter_events_origin UNIQUE (source_topic, partition_id, record_offset)
);

CREATE INDEX idx_dead_letter_events_payment_id ON dead_letter_events (payment_id);
CREATE INDEX idx_dead_letter_events_failed_at ON dead_letter_events (failed_at);
