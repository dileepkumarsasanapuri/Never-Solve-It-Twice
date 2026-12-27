-- =========================================================
-- V9: Knowledge embedding projection
--
-- Stores the current vector projection for each learning.
-- learning_proposals remains the canonical source of truth.
--
-- The vector column intentionally has no fixed dimension.
-- The configured embedding model determines dimensions.
-- HNSW indexing is deferred until that model is selected.
-- =========================================================

CREATE TABLE knowledge_embeddings (
    learning_id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    project_id UUID NOT NULL,

    -- Content revision represented by this embedding.
    revision INTEGER NOT NULL,

    -- Explicit provider:model identifier.
    embedding_model_id VARCHAR(200) NOT NULL,

    -- Dimension count returned by the embedding provider.
    dimensions INTEGER NOT NULL,

    -- SHA-256 hash of the exact indexed content.
    content_hash VARCHAR(64) NOT NULL,

    -- Unconstrained pgvector type; dimensions are validated below.
    embedding vector NOT NULL,

    indexed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_knowledge_embeddings_learning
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

    CONSTRAINT chk_knowledge_embeddings_revision
        CHECK (revision >= 1),

    CONSTRAINT chk_knowledge_embeddings_model
        CHECK (LENGTH(BTRIM(embedding_model_id)) > 0),

    CONSTRAINT chk_knowledge_embeddings_dimensions
        CHECK (
            dimensions > 0
            AND vector_dims(embedding) = dimensions
        ),

    CONSTRAINT chk_knowledge_embeddings_content_hash
        CHECK (content_hash ~ '^[0-9a-f]{64}$')
);

-- Supports project-scoped filtering by embedding model.
CREATE INDEX idx_knowledge_embeddings_project_model
    ON knowledge_embeddings (
        project_id,
        embedding_model_id
    );

-- Supports organization-scoped projection inspection.
CREATE INDEX idx_knowledge_embeddings_organization
    ON knowledge_embeddings (organization_id);
