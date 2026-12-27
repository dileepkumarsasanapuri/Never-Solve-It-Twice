
-- =========================================================
-- V8: Knowledge lifecycle
--
-- Creates:
--   1. learning_proposals
--   2. learning_reviews
--   3. outbox_events
--
-- Content revision, not JPA version, is used for outbox
-- aggregate_revision.
-- =========================================================


-- =========================================================
-- 1. Learning proposals
-- =========================================================

CREATE TABLE learning_proposals (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,

    source_resolution_id UUID NOT NULL,
    proposer_id UUID NOT NULL,

    -- Canonical learning content
    problem TEXT NOT NULL,
    symptoms TEXT NOT NULL,
    component VARCHAR(150) NOT NULL,
    root_cause TEXT NOT NULL,
    resolution_steps TEXT NOT NULL,

    preconditions TEXT,
    affected_versions TEXT[] NOT NULL DEFAULT '{}',
    verification TEXT NOT NULL,
    limitations TEXT,
    rollback TEXT,
    tags TEXT[] NOT NULL DEFAULT '{}',

    -- Independent lifecycle states
    lifecycle_status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    indexing_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',

    -- Content revision and optimistic locking
    revision INTEGER NOT NULL DEFAULT 1,
    version BIGINT NOT NULL DEFAULT 0,

    -- Supersession relationships
    supersedes_learning_id UUID,
    superseded_by_learning_id UUID,

    -- Approval metadata
    approved_by UUID,
    approved_revision INTEGER,
    approved_at TIMESTAMPTZ,

    -- Revocation metadata
    revoked_by UUID,
    revoked_at TIMESTAMPTZ,
    revocation_reason TEXT,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_learning_proposals_source_resolution
        FOREIGN KEY (
            source_resolution_id,
            project_id,
            organization_id
        )
        REFERENCES resolutions (
            id,
            project_id,
            organization_id
        )
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_proposals_proposer
        FOREIGN KEY (proposer_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_proposals_approved_by
        FOREIGN KEY (approved_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_proposals_revoked_by
        FOREIGN KEY (revoked_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_proposals_supersedes
        FOREIGN KEY (
            supersedes_learning_id,
            project_id,
            organization_id
        )
        REFERENCES learning_proposals (
            id,
            project_id,
            organization_id
        )
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_proposals_superseded_by
        FOREIGN KEY (
            superseded_by_learning_id,
            project_id,
            organization_id
        )
        REFERENCES learning_proposals (
            id,
            project_id,
            organization_id
        )
        ON DELETE RESTRICT,

    CONSTRAINT chk_learning_proposals_problem
        CHECK (LENGTH(BTRIM(problem)) > 0),

    CONSTRAINT chk_learning_proposals_symptoms
        CHECK (LENGTH(BTRIM(symptoms)) > 0),

    CONSTRAINT chk_learning_proposals_component
        CHECK (LENGTH(BTRIM(component)) > 0),

    CONSTRAINT chk_learning_proposals_root_cause
        CHECK (LENGTH(BTRIM(root_cause)) > 0),

    CONSTRAINT chk_learning_proposals_resolution_steps
        CHECK (LENGTH(BTRIM(resolution_steps)) > 0),

    CONSTRAINT chk_learning_proposals_verification
        CHECK (LENGTH(BTRIM(verification)) > 0),

    CONSTRAINT chk_learning_proposals_lifecycle_status
        CHECK (
            lifecycle_status IN (
                'DRAFT',
                'PENDING_REVIEW',
                'CHANGES_REQUESTED',
                'REJECTED',
                'APPROVED',
                'SUPERSEDED',
                'REVOKED'
            )
        ),

    CONSTRAINT chk_learning_proposals_indexing_status
        CHECK (
            indexing_status IN (
                'PENDING',
                'PROCESSING',
                'INDEXED',
                'RETRYING',
                'FAILED',
                'STALE'
            )
        ),

    CONSTRAINT chk_learning_proposals_revision
        CHECK (revision >= 1),

    CONSTRAINT chk_learning_proposals_version
        CHECK (version >= 0),

    CONSTRAINT chk_learning_proposals_approved_revision
        CHECK (
            approved_revision IS NULL
            OR approved_revision >= 1
        ),

    -- Approval provenance is mandatory for approved,
    -- superseded and revoked learnings.
    CONSTRAINT chk_learning_proposals_approval_metadata
        CHECK (
            (
                lifecycle_status IN (
                    'APPROVED',
                    'SUPERSEDED',
                    'REVOKED'
                )
                AND approved_by IS NOT NULL
                AND approved_revision IS NOT NULL
                AND approved_at IS NOT NULL
                AND approved_by <> proposer_id
                AND approved_revision = revision
            )
            OR
            (
                lifecycle_status NOT IN (
                    'APPROVED',
                    'SUPERSEDED',
                    'REVOKED'
                )
                AND approved_by IS NULL
                AND approved_revision IS NULL
                AND approved_at IS NULL
            )
        ),

    -- Revocation metadata is mandatory only when revoked.
    CONSTRAINT chk_learning_proposals_revocation_metadata
        CHECK (
            (
                lifecycle_status = 'REVOKED'
                AND revoked_by IS NOT NULL
                AND revoked_at IS NOT NULL
                AND revocation_reason IS NOT NULL
                AND LENGTH(BTRIM(revocation_reason)) > 0
            )
            OR
            (
                lifecycle_status <> 'REVOKED'
                AND revoked_by IS NULL
                AND revoked_at IS NULL
                AND revocation_reason IS NULL
            )
        ),

    -- A superseded learning must identify its replacement.
    CONSTRAINT chk_learning_proposals_supersession_status
        CHECK (
            (
                lifecycle_status = 'SUPERSEDED'
                AND superseded_by_learning_id IS NOT NULL
            )
            OR
            (
                lifecycle_status <> 'SUPERSEDED'
                AND superseded_by_learning_id IS NULL
            )
        ),

    CONSTRAINT chk_learning_proposals_no_self_supersession
        CHECK (
            supersedes_learning_id IS NULL
            OR supersedes_learning_id <> id
        ),

    CONSTRAINT chk_learning_proposals_no_self_superseded_by
        CHECK (
            superseded_by_learning_id IS NULL
            OR superseded_by_learning_id <> id
        ),

    CONSTRAINT uk_learning_proposals_id_project_org
        UNIQUE (id, project_id, organization_id)
);


-- A previous learning can have at most one direct replacement.
CREATE UNIQUE INDEX uk_learning_proposals_supersedes
    ON learning_proposals (supersedes_learning_id)
    WHERE supersedes_learning_id IS NOT NULL;

-- A replacement can replace at most one previous learning.
CREATE UNIQUE INDEX uk_learning_proposals_superseded_by
    ON learning_proposals (superseded_by_learning_id)
    WHERE superseded_by_learning_id IS NOT NULL;

CREATE INDEX idx_learning_proposals_project_status_created
    ON learning_proposals (
        project_id,
        lifecycle_status,
        created_at DESC
    );

CREATE INDEX idx_learning_proposals_source_resolution
    ON learning_proposals (source_resolution_id);

CREATE INDEX idx_learning_proposals_proposer
    ON learning_proposals (proposer_id);


-- =========================================================
-- 2. Learning review history
-- =========================================================

CREATE TABLE learning_reviews (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    learning_id UUID NOT NULL,

    reviewer_id UUID NOT NULL,

    action VARCHAR(30) NOT NULL,
    comments TEXT,

    -- Exact content revision considered by the reviewer.
    proposal_revision INTEGER NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_learning_reviews_learning
        FOREIGN KEY (
            learning_id,
            project_id,
            organization_id
        )
        REFERENCES learning_proposals (
            id,
            project_id,
            organization_id
        )
        ON DELETE RESTRICT,

    CONSTRAINT fk_learning_reviews_reviewer
        FOREIGN KEY (reviewer_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_learning_reviews_action
        CHECK (
            action IN (
                'APPROVED',
                'REJECTED',
                'CHANGES_REQUESTED',
                'SUPERSEDED',
                'REVOKED'
            )
        ),

    CONSTRAINT chk_learning_reviews_revision
        CHECK (proposal_revision >= 1),

    CONSTRAINT chk_learning_reviews_required_comments
        CHECK (
            action NOT IN ('REJECTED', 'CHANGES_REQUESTED')
            OR (
                comments IS NOT NULL
                AND LENGTH(BTRIM(comments)) > 0
            )
        )
);

CREATE INDEX idx_learning_reviews_learning_created
    ON learning_reviews (
        learning_id,
        created_at DESC
    );

CREATE INDEX idx_learning_reviews_reviewer
    ON learning_reviews (reviewer_id);


-- Review history is append-only.
CREATE OR REPLACE FUNCTION prevent_learning_review_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION
        'Learning review records are append-only. UPDATE and DELETE are prohibited.'
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_learning_reviews_append_only
BEFORE UPDATE OR DELETE
ON learning_reviews
FOR EACH ROW
EXECUTE FUNCTION prevent_learning_review_mutation();


-- =========================================================
-- 3. Transactional outbox
-- =========================================================

CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id UUID NOT NULL,

    -- Must contain the learning content revision,
    -- not the JPA optimistic-lock version.
    aggregate_revision INTEGER NOT NULL,

    event_type VARCHAR(50) NOT NULL,

    -- Concrete embedding model for INDEX_LEARNING.
    -- Reserved NONE value for DEACTIVATE.
    embedding_model_id VARCHAR(200) NOT NULL,

    -- Event data only. Never store credentials or secrets.
    payload JSONB NOT NULL DEFAULT '{}'::JSONB,

    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    lease_owner VARCHAR(200),
    lease_expires_at TIMESTAMPTZ,

    processed_at TIMESTAMPTZ,
    last_error_category VARCHAR(100),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_outbox_events_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_outbox_events_project
        FOREIGN KEY (project_id, organization_id)
        REFERENCES projects(id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_outbox_events_learning
        FOREIGN KEY (aggregate_id, project_id, organization_id)
        REFERENCES learning_proposals(id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_outbox_events_aggregate_type
        CHECK (aggregate_type = 'LEARNING'),

    CONSTRAINT chk_outbox_events_event_type
        CHECK (
            event_type IN (
                'INDEX_LEARNING',
                'DEACTIVATE'
            )
        ),

    CONSTRAINT chk_outbox_events_model
        CHECK (
            (
                event_type = 'INDEX_LEARNING'
                AND LENGTH(BTRIM(embedding_model_id)) > 0
                AND embedding_model_id <> 'NONE'
            )
            OR
            (
                event_type = 'DEACTIVATE'
                AND embedding_model_id = 'NONE'
            )
        ),

    CONSTRAINT chk_outbox_events_aggregate_revision
        CHECK (aggregate_revision >= 1),

    CONSTRAINT chk_outbox_events_attempts
        CHECK (attempts >= 0),

    CONSTRAINT chk_outbox_events_payload
        CHECK (JSONB_TYPEOF(payload) = 'object'),

    CONSTRAINT chk_outbox_events_lease
        CHECK (
            (
                lease_owner IS NULL
                AND lease_expires_at IS NULL
            )
            OR
            (
                lease_owner IS NOT NULL
                AND lease_expires_at IS NOT NULL
            )
        )
);


-- Idempotency key:
-- aggregate + content revision + model + event type.
CREATE UNIQUE INDEX uk_outbox_events_idempotency
    ON outbox_events (
        aggregate_id,
        aggregate_revision,
        embedding_model_id,
        event_type
    );

CREATE INDEX idx_outbox_events_pending
    ON outbox_events (
        next_attempt_at,
        created_at
    )
    WHERE processed_at IS NULL;

CREATE INDEX idx_outbox_events_expired_leases
    ON outbox_events (lease_expires_at)
    WHERE processed_at IS NULL
      AND lease_expires_at IS NOT NULL;
