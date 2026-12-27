ALTER TABLE outbox_events
    ADD COLUMN dead_lettered_at TIMESTAMPTZ;

ALTER TABLE outbox_events
    ADD CONSTRAINT chk_outbox_events_terminal_state
    CHECK (
        NOT (
            processed_at IS NOT NULL
            AND dead_lettered_at IS NOT NULL
        )
    );

DROP INDEX idx_outbox_events_pending;

CREATE INDEX idx_outbox_events_pending
    ON outbox_events (
        next_attempt_at,
        created_at
    )
    WHERE processed_at IS NULL
      AND dead_lettered_at IS NULL;

DROP INDEX idx_outbox_events_expired_leases;

CREATE INDEX idx_outbox_events_expired_leases
    ON outbox_events (lease_expires_at)
    WHERE processed_at IS NULL
      AND dead_lettered_at IS NULL
      AND lease_expires_at IS NOT NULL;