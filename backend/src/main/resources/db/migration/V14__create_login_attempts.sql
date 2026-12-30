-- =========================================================
-- V14: Distributed PostgreSQL-backed login throttling
--      (stores SHA-256 attempt keys only; no raw email/IP)
-- =========================================================

CREATE TABLE login_attempts (
    attempt_key CHAR(64) PRIMARY KEY,
    failed_count INTEGER NOT NULL CHECK (failed_count >= 1),
    window_started_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_login_attempts_window
        CHECK (expires_at > window_started_at)
);

CREATE INDEX idx_login_attempts_expires_at
    ON login_attempts (expires_at);
