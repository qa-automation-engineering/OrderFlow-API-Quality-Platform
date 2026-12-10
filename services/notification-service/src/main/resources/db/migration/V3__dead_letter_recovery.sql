CREATE TABLE dead_letter_recovery (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_topic TEXT NOT NULL,
    source_partition INT NOT NULL CHECK (source_partition >= 0),
    source_offset BIGINT NOT NULL CHECK (source_offset >= 0),
    event_id UUID,
    order_id UUID,
    message_type TEXT NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','RUNNING','RECOVERED','QUARANTINED')),
    recoverable BOOLEAN NOT NULL DEFAULT FALSE,
    attempts INT NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 5),
    manual_requeues INT NOT NULL DEFAULT 0 CHECK (manual_requeues BETWEEN 0 AND 3),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_failure VARCHAR(180) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(source_topic,source_partition,source_offset),
    CHECK (status='QUARANTINED' OR (recoverable AND event_id IS NOT NULL AND order_id IS NOT NULL))
);
CREATE INDEX recovery_due ON dead_letter_recovery(next_attempt_at,id)
    WHERE status IN ('PENDING','RUNNING');
CREATE INDEX recovery_order ON dead_letter_recovery(order_id);
