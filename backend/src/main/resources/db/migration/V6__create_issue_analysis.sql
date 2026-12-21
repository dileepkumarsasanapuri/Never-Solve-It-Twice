
-- =========================================================
-- V6: Issue AI analysis
-- =========================================================

CREATE TABLE issue_analyses (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    issue_id UUID NOT NULL,

    requested_by UUID NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED',

    attempt_number INTEGER NOT NULL DEFAULT 1,

    provider VARCHAR(100),
    model VARCHAR(150),

    result JSONB,

    error_code VARCHAR(100),
    error_message TEXT,

    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,

    version BIGINT NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- Tenant-safe issue relationship
    CONSTRAINT fk_issue_analyses_issue
        FOREIGN KEY (issue_id, project_id, organization_id)
        REFERENCES issues(id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_issue_analyses_requested_by
        FOREIGN KEY (requested_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    -- Analysis lifecycle
    CONSTRAINT chk_issue_analyses_status
        CHECK (
            status IN (
                'QUEUED',
                'PROCESSING',
                'COMPLETED',
                'FAILED'
            )
        ),

    CONSTRAINT chk_issue_analyses_attempt_number
        CHECK (attempt_number >= 1),

    CONSTRAINT chk_issue_analyses_version
        CHECK (version >= 0),

    -- Result must be a JSON object when present
    CONSTRAINT chk_issue_analyses_result
        CHECK (
            result IS NULL
            OR jsonb_typeof(result) = 'object'
        ),

    -- Completed analysis must contain a result
    CONSTRAINT chk_issue_analyses_completed
        CHECK (
            status <> 'COMPLETED'
            OR (
                result IS NOT NULL
                AND started_at IS NOT NULL
                AND completed_at IS NOT NULL
                AND error_code IS NULL
                AND error_message IS NULL
            )
        ),

    -- Failed analysis must contain failure information
    CONSTRAINT chk_issue_analyses_failed
        CHECK (
            status <> 'FAILED'
            OR (
                started_at IS NOT NULL
                AND completed_at IS NOT NULL
                AND error_code IS NOT NULL
                AND LENGTH(BTRIM(error_code)) > 0
                AND error_message IS NOT NULL
                AND LENGTH(BTRIM(error_message)) > 0
                AND result IS NULL
            )
        ),

    -- Queued and processing timestamp consistency
    CONSTRAINT chk_issue_analyses_timestamps
        CHECK (
            (
                status = 'QUEUED'
                AND started_at IS NULL
                AND completed_at IS NULL
            )
            OR
            (
                status = 'PROCESSING'
                AND started_at IS NOT NULL
                AND completed_at IS NULL
            )
            OR
            (
                status IN ('COMPLETED', 'FAILED')
                AND started_at IS NOT NULL
                AND completed_at IS NOT NULL
                AND completed_at >= started_at
            )
        ),

    CONSTRAINT uk_issue_analyses_issue_attempt
        UNIQUE (issue_id, attempt_number)
);

-- Analysis history for an issue
CREATE INDEX idx_issue_analyses_issue_created
    ON issue_analyses (issue_id, created_at DESC);

-- Project-level analysis status queries
CREATE INDEX idx_issue_analyses_project_status
    ON issue_analyses (project_id, status, created_at DESC);

-- Track analysis requests made by users
CREATE INDEX idx_issue_analyses_requested_by
    ON issue_analyses (requested_by);

-- Prevent multiple active analysis jobs for the same issue.
CREATE UNIQUE INDEX uk_issue_analyses_active_issue
    ON issue_analyses (issue_id)
    WHERE status IN ('QUEUED', 'PROCESSING');
