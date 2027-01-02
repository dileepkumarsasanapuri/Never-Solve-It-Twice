-- =========================================================
-- V15: Read-only GitHub repository integration
--
-- Creates:
--   1. project_repositories
--   2. repository_syncs (dedicated lease-based sync queue)
--   3. repository_revisions (immutable indexing generations)
--   4. repository_files (revision-scoped file metadata)
--   5. repository_code_chunks (revision-scoped chunks + optional pgvector + tsvector)
--   6. github_webhook_deliveries (webhook delivery idempotency)
--
-- Notes:
--   - Does NOT modify outbox_events or learning-indexing tables.
--   - Never stores GitHub App private keys, webhook secrets, or installation tokens.
--   - Allows the same github_repository_id across different projects; enforces
--     uniqueness per project (plus initial 1-active-repo-per-project cap).
--   - Cleanup worker never DELETEs repository_revisions rows; it transitions
--     them PURGING -> PURGED while deleting repository_files in batches
--     (cascading repository_code_chunks), preserving ON DELETE RESTRICT FKs.
--   - Application activation fencing MUST evaluate lease expiry using
--     PostgreSQL clock_timestamp(), not CURRENT_TIMESTAMP or JVM time.
-- =========================================================


-- =========================================================
-- 1. Project repository bindings
-- =========================================================

CREATE TABLE project_repositories (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,

    -- Non-secret GitHub App references (tokens/keys are never stored here).
    github_installation_id BIGINT NOT NULL,
    github_repository_id BIGINT NOT NULL,
    repository_full_name VARCHAR(300) NOT NULL,
    is_private BOOLEAN NOT NULL,

    selected_branch VARCHAR(255) NOT NULL,

    -- Nullable FK to repository_revisions added via ALTER TABLE in section 4
    -- to keep table creation strictly acyclic.
    active_revision_id UUID,

    -- Monotonic generation counters updated under row lock; never reset or reused.
    -- last_activated_generation fences stale revisions even after active_revision_id
    -- is cleared during disconnect or fail-closed exclusion tightening.
    last_generation_allocated BIGINT NOT NULL DEFAULT 0,
    last_activated_generation BIGINT NOT NULL DEFAULT 0,

    last_synced_commit_sha VARCHAR(40),
    last_synced_at TIMESTAMPTZ,

    -- Project-specific path exclusion additions and SHA-256 of canonical sorted globs.
    excluded_path_globs TEXT[] NOT NULL DEFAULT '{}',
    excluded_globs_hash VARCHAR(64) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'CONNECTED',
    last_error_category VARCHAR(100),

    connected_by UUID NOT NULL,
    -- Nullable when disconnected by a GitHub installation webhook rather than a user.
    disconnected_by UUID,
    disconnected_at TIMESTAMPTZ,

    -- Optimistic locking / ETag version.
    version BIGINT NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_project_repositories_project
        FOREIGN KEY (project_id, organization_id)
        REFERENCES projects (id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_project_repositories_connected_by
        FOREIGN KEY (connected_by)
        REFERENCES users (id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_project_repositories_disconnected_by
        FOREIGN KEY (disconnected_by)
        REFERENCES users (id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_project_repositories_installation_id
        CHECK (github_installation_id > 0),

    CONSTRAINT chk_project_repositories_github_repo_id
        CHECK (github_repository_id > 0),

    CONSTRAINT chk_project_repositories_full_name
        CHECK (LENGTH(BTRIM(repository_full_name)) > 0),

    CONSTRAINT chk_project_repositories_selected_branch
        CHECK (LENGTH(BTRIM(selected_branch)) > 0),

    CONSTRAINT chk_project_repositories_generations
        CHECK (
            last_generation_allocated >= 0
            AND last_activated_generation >= 0
            AND last_activated_generation <= last_generation_allocated
        ),

    CONSTRAINT chk_project_repositories_last_synced_sha
        CHECK (
            last_synced_commit_sha IS NULL
            OR last_synced_commit_sha ~ '^[0-9a-f]{40}$'
        ),

    CONSTRAINT chk_project_repositories_excluded_globs_hash
        CHECK (excluded_globs_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_project_repositories_status
        CHECK (
            status IN (
                'CONNECTED',
                'SYNCING',
                'ERROR',
                'DISCONNECTED'
            )
        ),

    CONSTRAINT chk_project_repositories_last_error_category
        CHECK (
            last_error_category IS NULL
            OR LENGTH(BTRIM(last_error_category)) > 0
        ),

    CONSTRAINT chk_project_repositories_disconnected_metadata
        CHECK (
            (
                status = 'DISCONNECTED'
                AND disconnected_at IS NOT NULL
                AND active_revision_id IS NULL
            )
            OR
            (
                status <> 'DISCONNECTED'
                AND disconnected_at IS NULL
                AND disconnected_by IS NULL
            )
        ),

    CONSTRAINT chk_project_repositories_version
        CHECK (version >= 0),

    CONSTRAINT uk_project_repositories_id_project_org
        UNIQUE (id, project_id, organization_id)
);

-- Allow the same GitHub repository across multiple projects while preventing
-- duplicate active bindings within the same project.
CREATE UNIQUE INDEX uk_project_repositories_project_github_repo
    ON project_repositories (project_id, github_repository_id)
    WHERE status <> 'DISCONNECTED';

-- Initial product limit: one active repository per project.
CREATE UNIQUE INDEX uk_project_repositories_active_project
    ON project_repositories (project_id)
    WHERE status <> 'DISCONNECTED';

-- Supports multi-project webhook fan-out for a GitHub repository.
CREATE INDEX idx_project_repositories_github_repo
    ON project_repositories (github_repository_id)
    WHERE status <> 'DISCONNECTED';

-- Supports installation suspend/delete webhooks and shared-installation token checks.
CREATE INDEX idx_project_repositories_installation
    ON project_repositories (github_installation_id)
    WHERE status <> 'DISCONNECTED';

CREATE INDEX idx_project_repositories_connected_by
    ON project_repositories (connected_by);


-- =========================================================
-- 2. Repository sync history & dedicated lease-based queue
-- =========================================================

CREATE TABLE repository_syncs (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    repository_id UUID NOT NULL,

    sync_mode VARCHAR(20) NOT NULL,
    trigger_type VARCHAR(30) NOT NULL,
    branch VARCHAR(255) NOT NULL,

    base_commit_sha VARCHAR(40),
    target_commit_sha VARCHAR(40),

    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED',

    files_processed INTEGER NOT NULL DEFAULT 0,
    files_reused INTEGER NOT NULL DEFAULT 0,
    files_skipped INTEGER NOT NULL DEFAULT 0,
    chunks_indexed INTEGER NOT NULL DEFAULT 0,
    chunks_reused INTEGER NOT NULL DEFAULT 0,

    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    lease_owner VARCHAR(200),
    lease_expires_at TIMESTAMPTZ,
    lease_recovery_count INTEGER NOT NULL DEFAULT 0,

    dead_lettered_at TIMESTAMPTZ,

    -- Sanitized error metadata only; never store tokens or private source code.
    error_category VARCHAR(100),
    error_summary VARCHAR(500),

    -- Nullable for webhook-triggered syncs.
    requested_by UUID,

    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_repository_syncs_repository
        FOREIGN KEY (repository_id, project_id, organization_id)
        REFERENCES project_repositories (id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_repository_syncs_requested_by
        FOREIGN KEY (requested_by)
        REFERENCES users (id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_repository_syncs_mode
        CHECK (sync_mode IN ('FULL', 'INCREMENTAL')),

    CONSTRAINT chk_repository_syncs_trigger_type
        CHECK (
            trigger_type IN (
                'INITIAL',
                'WEBHOOK_PUSH',
                'MANUAL',
                'BRANCH_CHANGE',
                'REINDEX',
                'EXCLUSION_CHANGE'
            )
        ),

    CONSTRAINT chk_repository_syncs_branch
        CHECK (LENGTH(BTRIM(branch)) > 0),

    CONSTRAINT chk_repository_syncs_base_sha
        CHECK (
            base_commit_sha IS NULL
            OR base_commit_sha ~ '^[0-9a-f]{40}$'
        ),

    CONSTRAINT chk_repository_syncs_target_sha
        CHECK (
            target_commit_sha IS NULL
            OR target_commit_sha ~ '^[0-9a-f]{40}$'
        ),

    CONSTRAINT chk_repository_syncs_status
        CHECK (
            status IN (
                'QUEUED',
                'PROCESSING',
                'COMPLETED',
                'FAILED',
                'CANCELLED'
            )
        ),

    CONSTRAINT chk_repository_syncs_counts
        CHECK (
            files_processed >= 0
            AND files_reused >= 0
            AND files_skipped >= 0
            AND chunks_indexed >= 0
            AND chunks_reused >= 0
        ),

    CONSTRAINT chk_repository_syncs_attempts
        CHECK (
            attempts >= 0
            AND lease_recovery_count >= 0
        ),

    CONSTRAINT chk_repository_syncs_lease
        CHECK (
            (
                lease_owner IS NULL
                AND lease_expires_at IS NULL
            )
            OR
            (
                lease_owner IS NOT NULL
                AND LENGTH(BTRIM(lease_owner)) > 0
                AND lease_expires_at IS NOT NULL
            )
        ),

    CONSTRAINT chk_repository_syncs_dead_letter
        CHECK (
            dead_lettered_at IS NULL
            OR status = 'FAILED'
        ),

    CONSTRAINT chk_repository_syncs_error_category
        CHECK (
            error_category IS NULL
            OR LENGTH(BTRIM(error_category)) > 0
        ),

    CONSTRAINT chk_repository_syncs_state_consistency
        CHECK (
            (
                status = 'QUEUED'
                AND lease_owner IS NULL
                AND completed_at IS NULL
            )
            OR
            (
                status = 'PROCESSING'
                AND lease_owner IS NOT NULL
                AND started_at IS NOT NULL
                AND completed_at IS NULL
            )
            OR
            (
                status = 'COMPLETED'
                AND lease_owner IS NULL
                AND started_at IS NOT NULL
                AND completed_at IS NOT NULL
                AND completed_at >= started_at
                AND error_category IS NULL
            )
            OR
            (
                status = 'FAILED'
                AND lease_owner IS NULL
                AND completed_at IS NOT NULL
                AND (started_at IS NULL OR completed_at >= started_at)
                AND error_category IS NOT NULL
            )
            OR
            (
                status = 'CANCELLED'
                AND lease_owner IS NULL
                AND completed_at IS NOT NULL
                AND (started_at IS NULL OR completed_at >= started_at)
            )
        ),

    CONSTRAINT uk_repository_syncs_id_repo_project_org
        UNIQUE (id, repository_id, project_id, organization_id)
);

-- At most one sync may be actively PROCESSING per repository binding.
CREATE UNIQUE INDEX uk_repository_syncs_processing_repo
    ON repository_syncs (repository_id)
    WHERE status = 'PROCESSING';

-- Deduplicate queued pushes targeting the same branch and commit SHA.
CREATE UNIQUE INDEX uk_repository_syncs_queued_branch_sha
    ON repository_syncs (repository_id, branch, target_commit_sha)
    WHERE status = 'QUEUED'
      AND target_commit_sha IS NOT NULL;

CREATE INDEX idx_repository_syncs_claimable
    ON repository_syncs (next_attempt_at, created_at, id)
    WHERE status = 'QUEUED'
      AND dead_lettered_at IS NULL;

CREATE INDEX idx_repository_syncs_expired_leases
    ON repository_syncs (lease_expires_at)
    WHERE status = 'PROCESSING';

CREATE INDEX idx_repository_syncs_repo_created
    ON repository_syncs (repository_id, created_at DESC);


-- =========================================================
-- 3. Immutable repository indexing generations (revisions)
-- =========================================================

CREATE TABLE repository_revisions (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    repository_id UUID NOT NULL,

    created_by_sync_id UUID NOT NULL,
    parent_revision_id UUID,

    generation BIGINT NOT NULL,
    branch VARCHAR(255) NOT NULL,
    commit_sha VARCHAR(40) NOT NULL,

    -- Canonical SHA-256 of excluded_path_globs used to build this revision.
    -- Activation verifies this matches project_repositories.excluded_globs_hash.
    excluded_globs_hash VARCHAR(64) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'BUILDING',
    purge_reason VARCHAR(40),

    files_indexed INTEGER NOT NULL DEFAULT 0,
    chunks_indexed INTEGER NOT NULL DEFAULT 0,

    -- Explicit provider:model identifier when embeddings were generated for this revision.
    embedding_model_id VARCHAR(200),
    embedding_dimensions INTEGER,

    activated_at TIMESTAMPTZ,
    superseded_at TIMESTAMPTZ,
    failed_at TIMESTAMPTZ,
    purge_requested_at TIMESTAMPTZ,
    purged_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_repository_revisions_id_repo_project_org
        UNIQUE (id, repository_id, project_id, organization_id),

    CONSTRAINT uk_repository_revisions_repo_generation
        UNIQUE (repository_id, generation),

    CONSTRAINT fk_repository_revisions_repository
        FOREIGN KEY (repository_id, project_id, organization_id)
        REFERENCES project_repositories (id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_repository_revisions_sync
        FOREIGN KEY (created_by_sync_id, repository_id, project_id, organization_id)
        REFERENCES repository_syncs (id, repository_id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_repository_revisions_parent
        FOREIGN KEY (parent_revision_id, repository_id, project_id, organization_id)
        REFERENCES repository_revisions (id, repository_id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_repository_revisions_no_self_parent
        CHECK (
            parent_revision_id IS NULL
            OR parent_revision_id <> id
        ),

    CONSTRAINT chk_repository_revisions_generation
        CHECK (generation >= 1),

    CONSTRAINT chk_repository_revisions_branch
        CHECK (LENGTH(BTRIM(branch)) > 0),

    CONSTRAINT chk_repository_revisions_commit_sha
        CHECK (commit_sha ~ '^[0-9a-f]{40}$'),

    CONSTRAINT chk_repository_revisions_excluded_globs_hash
        CHECK (excluded_globs_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_repository_revisions_status
        CHECK (
            status IN (
                'BUILDING',
                'ACTIVE',
                'SUPERSEDED',
                'FAILED',
                'PURGING',
                'PURGED'
            )
        ),

    CONSTRAINT chk_repository_revisions_purge_reason
        CHECK (
            purge_reason IS NULL
            OR purge_reason IN (
                'SUPERSEDED',
                'FAILED',
                'DISCONNECTED',
                'EXCLUSIONS_TIGHTENED'
            )
        ),

    CONSTRAINT chk_repository_revisions_purge_reason_origin
        CHECK (
            purge_reason IS NULL
            OR (purge_reason = 'SUPERSEDED' AND superseded_at IS NOT NULL)
            OR (purge_reason = 'FAILED' AND failed_at IS NOT NULL)
            OR purge_reason IN ('DISCONNECTED', 'EXCLUSIONS_TIGHTENED')
        ),

    CONSTRAINT chk_repository_revisions_counts
        CHECK (
            files_indexed >= 0
            AND chunks_indexed >= 0
        ),

    CONSTRAINT chk_repository_revisions_embedding_pair
        CHECK (
            (
                embedding_model_id IS NULL
                AND embedding_dimensions IS NULL
            )
            OR
            (
                embedding_model_id IS NOT NULL
                AND LENGTH(BTRIM(embedding_model_id)) > 0
                AND embedding_dimensions IS NOT NULL
                AND embedding_dimensions > 0
            )
        ),

    CONSTRAINT chk_repository_revisions_state_consistency
        CHECK (
            (
                status = 'BUILDING'
                AND activated_at IS NULL
                AND superseded_at IS NULL
                AND failed_at IS NULL
                AND purge_requested_at IS NULL
                AND purge_reason IS NULL
                AND purged_at IS NULL
            )
            OR
            (
                status = 'ACTIVE'
                AND activated_at IS NOT NULL
                AND superseded_at IS NULL
                AND failed_at IS NULL
                AND purge_requested_at IS NULL
                AND purge_reason IS NULL
                AND purged_at IS NULL
            )
            OR
            (
                status = 'SUPERSEDED'
                AND activated_at IS NOT NULL
                AND superseded_at IS NOT NULL
                AND superseded_at >= activated_at
                AND failed_at IS NULL
                AND purge_requested_at IS NULL
                AND purge_reason IS NULL
                AND purged_at IS NULL
            )
            OR
            (
                status = 'FAILED'
                AND activated_at IS NULL
                AND superseded_at IS NULL
                AND failed_at IS NOT NULL
                AND purge_requested_at IS NULL
                AND purge_reason IS NULL
                AND purged_at IS NULL
            )
            OR
            (
                status = 'PURGING'
                AND purge_requested_at IS NOT NULL
                AND purge_reason IS NOT NULL
                AND purged_at IS NULL
            )
            OR
            (
                status = 'PURGED'
                AND purge_requested_at IS NOT NULL
                AND purge_reason IS NOT NULL
                AND purged_at IS NOT NULL
                AND purged_at >= purge_requested_at
            )
        )
);

-- At most one ACTIVE revision per repository binding.
-- Activation must update and flush the old ACTIVE row to SUPERSEDED before
-- updating the new BUILDING row to ACTIVE.
CREATE UNIQUE INDEX uk_repository_revisions_active_repo
    ON repository_revisions (repository_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_repository_revisions_cleanup
    ON repository_revisions (status, superseded_at, failed_at, purge_requested_at)
    WHERE status IN ('FAILED', 'SUPERSEDED', 'PURGING');

CREATE INDEX idx_repository_revisions_sync
    ON repository_revisions (created_by_sync_id);


-- =========================================================
-- 4. Close active_revision_id FK on project_repositories
-- =========================================================

ALTER TABLE project_repositories
    ADD CONSTRAINT fk_project_repositories_active_revision
        FOREIGN KEY (active_revision_id, id, project_id, organization_id)
        REFERENCES repository_revisions (id, repository_id, project_id, organization_id)
        ON DELETE RESTRICT;


-- =========================================================
-- 5. Revision-scoped repository files
-- =========================================================

CREATE TABLE repository_files (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    repository_id UUID NOT NULL,
    revision_id UUID NOT NULL,

    file_path VARCHAR(1024) NOT NULL,
    language VARCHAR(50),
    is_test_file BOOLEAN NOT NULL DEFAULT FALSE,

    content_hash VARCHAR(64) NOT NULL,
    git_blob_sha VARCHAR(40),

    byte_size INTEGER NOT NULL,
    line_count INTEGER NOT NULL,
    -- Commit SHA that last produced this file entry (e.g. carried forward during
    -- incremental sync). repository_revisions.commit_sha is the authoritative
    -- snapshot commit SHA for citations and retrieval.
    commit_sha VARCHAR(40) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_repository_files_revision
        FOREIGN KEY (revision_id, repository_id, project_id, organization_id)
        REFERENCES repository_revisions (id, repository_id, project_id, organization_id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_repository_files_path
        CHECK (
            LENGTH(BTRIM(file_path)) > 0
            AND file_path NOT LIKE '/%'
            AND file_path !~ '(^|/)\.\.(/|$)'
        ),

    CONSTRAINT chk_repository_files_content_hash
        CHECK (content_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_repository_files_git_blob_sha
        CHECK (
            git_blob_sha IS NULL
            OR git_blob_sha ~ '^[0-9a-f]{40}$'
        ),

    CONSTRAINT chk_repository_files_sizes
        CHECK (
            byte_size >= 0
            AND line_count >= 0
        ),

    CONSTRAINT chk_repository_files_commit_sha
        CHECK (commit_sha ~ '^[0-9a-f]{40}$'),

    CONSTRAINT uk_repository_files_revision_path
        UNIQUE (revision_id, file_path),

    CONSTRAINT uk_repository_files_id_rev_repo_project_org
        UNIQUE (id, revision_id, repository_id, project_id, organization_id)
);

CREATE INDEX idx_repository_files_revision
    ON repository_files (revision_id);


-- =========================================================
-- 6. Revision-scoped code chunks + optional vector + FTS
-- =========================================================

CREATE TABLE repository_code_chunks (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,
    repository_id UUID NOT NULL,
    revision_id UUID NOT NULL,
    file_id UUID NOT NULL,

    -- Chunk-specific fields only; file_path, language, and is_test_file come
    -- from repository_files, and snapshot commit_sha comes from repository_revisions.
    symbol_name VARCHAR(255),

    chunk_index INTEGER NOT NULL,
    start_line INTEGER NOT NULL,
    end_line INTEGER NOT NULL,

    content TEXT NOT NULL,
    content_hash VARCHAR(64) NOT NULL,

    -- Unconstrained pgvector column; dimensions validated when embedding is present.
    -- Nullable so lexical indexing works when embeddings are disabled or unavailable.
    embedding_model_id VARCHAR(200),
    dimensions INTEGER,
    embedding vector,

    search_vector tsvector NOT NULL,

    indexed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_repository_code_chunks_file
        FOREIGN KEY (file_id, revision_id, repository_id, project_id, organization_id)
        REFERENCES repository_files (id, revision_id, repository_id, project_id, organization_id)
        ON DELETE CASCADE,

    CONSTRAINT chk_repository_code_chunks_chunk_index
        CHECK (chunk_index >= 0),

    CONSTRAINT chk_repository_code_chunks_line_range
        CHECK (
            start_line >= 1
            AND end_line >= start_line
        ),

    CONSTRAINT chk_repository_code_chunks_content
        CHECK (LENGTH(content) > 0),

    CONSTRAINT chk_repository_code_chunks_content_hash
        CHECK (content_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_repository_code_chunks_embedding_pair
        CHECK (
            (
                embedding IS NULL
                AND embedding_model_id IS NULL
                AND dimensions IS NULL
            )
            OR
            (
                embedding IS NOT NULL
                AND embedding_model_id IS NOT NULL
                AND LENGTH(BTRIM(embedding_model_id)) > 0
                AND dimensions IS NOT NULL
                AND dimensions > 0
                AND vector_dims(embedding) = dimensions
            )
        ),

    CONSTRAINT uk_repository_code_chunks_file_index
        UNIQUE (file_id, chunk_index)
);

CREATE OR REPLACE FUNCTION build_repository_code_chunk_search_vector(
    p_file_path TEXT,
    p_symbol_name TEXT,
    p_content TEXT
)
RETURNS tsvector
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT to_tsvector(
        'simple',
        concat_ws(
            ' ',
            p_file_path,
            translate(p_file_path, '/._-', '    '),
            p_symbol_name,
            p_content
        )
    );
$$;

CREATE OR REPLACE FUNCTION update_repository_code_chunk_search_vector()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_file_path VARCHAR(1024);
BEGIN
    SELECT f.file_path
      INTO v_file_path
      FROM repository_files f
     WHERE f.id = NEW.file_id
       AND f.revision_id = NEW.revision_id
       AND f.repository_id = NEW.repository_id
       AND f.project_id = NEW.project_id
       AND f.organization_id = NEW.organization_id;

    NEW.search_vector := build_repository_code_chunk_search_vector(
        v_file_path,
        NEW.symbol_name,
        NEW.content
    );
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_repository_code_chunks_search_vector
BEFORE INSERT OR UPDATE OF file_id, revision_id, repository_id, project_id, organization_id, symbol_name, content
ON repository_code_chunks
FOR EACH ROW
EXECUTE FUNCTION update_repository_code_chunk_search_vector();

CREATE OR REPLACE FUNCTION refresh_chunk_search_vector_on_file_path_change()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    UPDATE repository_code_chunks c
       SET search_vector = build_repository_code_chunk_search_vector(
           NEW.file_path,
           c.symbol_name,
           c.content
       )
     WHERE c.file_id = NEW.id
       AND c.revision_id = NEW.revision_id
       AND c.repository_id = NEW.repository_id
       AND c.project_id = NEW.project_id
       AND c.organization_id = NEW.organization_id;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_repository_files_refresh_chunk_search_vector
AFTER UPDATE OF file_path
ON repository_files
FOR EACH ROW
WHEN (OLD.file_path IS DISTINCT FROM NEW.file_path)
EXECUTE FUNCTION refresh_chunk_search_vector_on_file_path_change();

CREATE INDEX idx_repository_code_chunks_search_vector
    ON repository_code_chunks
    USING GIN (search_vector);

CREATE INDEX idx_repository_code_chunks_rev_model
    ON repository_code_chunks (revision_id, embedding_model_id, dimensions)
    WHERE embedding IS NOT NULL;

CREATE INDEX idx_repository_code_chunks_repo_rev
    ON repository_code_chunks (repository_id, revision_id);


-- =========================================================
-- 7. GitHub webhook delivery idempotency
-- =========================================================

CREATE TABLE github_webhook_deliveries (
    delivery_id UUID PRIMARY KEY,

    event_type VARCHAR(50) NOT NULL,
    github_repository_id BIGINT,

    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT chk_github_webhook_deliveries_event_type
        CHECK (LENGTH(BTRIM(event_type)) > 0),

    CONSTRAINT chk_github_webhook_deliveries_github_repo_id
        CHECK (
            github_repository_id IS NULL
            OR github_repository_id > 0
        ),

    CONSTRAINT chk_github_webhook_deliveries_window
        CHECK (expires_at > received_at)
);

CREATE INDEX idx_github_webhook_deliveries_expires_at
    ON github_webhook_deliveries (expires_at);
