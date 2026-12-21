
-- =========================================================
-- V4: Issues, resolutions and verification records
-- =========================================================

-- 1. Issues
CREATE TABLE issues (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    created_by UUID NOT NULL,

    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,

    component VARCHAR(150),
    error_signature TEXT,
    environment TEXT,
    affected_version VARCHAR(150),

    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',

    version BIGINT NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_issues_project_org
        FOREIGN KEY (project_id, organization_id)
        REFERENCES projects(id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_issues_created_by
        FOREIGN KEY (created_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_issues_title
        CHECK (LENGTH(BTRIM(title)) > 0),

    CONSTRAINT chk_issues_description
        CHECK (LENGTH(BTRIM(description)) > 0),

    CONSTRAINT chk_issues_status
        CHECK (
            status IN (
                'OPEN',
                'ANALYSIS_QUEUED',
                'ANALYZING',
                'RESOLVED',
                'CLOSED',
                'REOPENED'
            )
        ),

    CONSTRAINT chk_issues_version
        CHECK (version >= 0),

    CONSTRAINT uk_issues_id_project_org
        UNIQUE (id, project_id, organization_id)
);

CREATE INDEX idx_issues_project_created
    ON issues (project_id, created_at DESC);

CREATE INDEX idx_issues_project_status
    ON issues (project_id, status);

CREATE INDEX idx_issues_created_by
    ON issues (created_by);


-- 2. Resolutions
CREATE TABLE resolutions (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    issue_id UUID NOT NULL,

    author_id UUID NOT NULL,

    change_summary TEXT NOT NULL,
    resolution_steps TEXT NOT NULL,

    status VARCHAR(30) NOT NULL DEFAULT 'RECORDED',

    version BIGINT NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_resolutions_issue
        FOREIGN KEY (issue_id, project_id, organization_id)
        REFERENCES issues(id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_resolutions_author
        FOREIGN KEY (author_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_resolutions_summary
        CHECK (LENGTH(BTRIM(change_summary)) > 0),

    CONSTRAINT chk_resolutions_steps
        CHECK (LENGTH(BTRIM(resolution_steps)) > 0),

    CONSTRAINT chk_resolutions_status
        CHECK (
            status IN (
                'RECORDED',
                'PENDING_VERIFICATION',
                'VERIFIED',
                'VERIFICATION_FAILED',
                'WITHDRAWN'
            )
        ),

    CONSTRAINT chk_resolutions_version
        CHECK (version >= 0),

    CONSTRAINT uk_resolutions_id_project_org
        UNIQUE (id, project_id, organization_id)
);

CREATE INDEX idx_resolutions_issue_created
    ON resolutions (issue_id, created_at DESC);

CREATE INDEX idx_resolutions_project_status
    ON resolutions (project_id, status);


-- 3. Verification records
CREATE TABLE verification_records (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    resolution_id UUID NOT NULL,

    verifier_id UUID NOT NULL,

    method VARCHAR(100) NOT NULL,
    outcome VARCHAR(20) NOT NULL,

    evidence_summary TEXT NOT NULL,
    evidence_reference TEXT,

    verified_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_verification_records_resolution
        FOREIGN KEY (resolution_id, project_id, organization_id)
        REFERENCES resolutions(id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_verification_records_verifier
        FOREIGN KEY (verifier_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_verification_method
        CHECK (LENGTH(BTRIM(method)) > 0),

    CONSTRAINT chk_verification_outcome
        CHECK (outcome IN ('SUCCESS', 'FAILURE')),

    CONSTRAINT chk_verification_evidence
        CHECK (LENGTH(BTRIM(evidence_summary)) > 0)
);

CREATE INDEX idx_verification_records_resolution
    ON verification_records (resolution_id, verified_at DESC);

CREATE INDEX idx_verification_records_project
    ON verification_records (project_id, verified_at DESC);

CREATE INDEX idx_verification_records_verifier
    ON verification_records (verifier_id);
