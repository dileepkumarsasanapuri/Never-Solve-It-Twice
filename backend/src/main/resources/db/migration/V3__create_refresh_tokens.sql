
CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY,

    user_id UUID NOT NULL,
    family_id UUID NOT NULL,

    token_hash VARCHAR(64) NOT NULL,

    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,

    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,

    replaced_by_token_id UUID,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_refresh_tokens_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_refresh_tokens_id_user_family
        UNIQUE (id, user_id, family_id),

    CONSTRAINT fk_refresh_tokens_replacement
        FOREIGN KEY (replaced_by_token_id, user_id, family_id)
        REFERENCES refresh_tokens(id, user_id, family_id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_refresh_tokens_token_hash
        UNIQUE (token_hash),

    CONSTRAINT uq_refresh_tokens_replaced_by
        UNIQUE (replaced_by_token_id),

    CONSTRAINT chk_refresh_tokens_hash_format
        CHECK (token_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_refresh_tokens_expiry
        CHECK (expires_at > issued_at),

    CONSTRAINT chk_refresh_tokens_consumed_time
        CHECK (consumed_at IS NULL OR consumed_at >= issued_at),

    CONSTRAINT chk_refresh_tokens_revoked_time
        CHECK (revoked_at IS NULL OR revoked_at >= issued_at),

    CONSTRAINT chk_refresh_tokens_not_self_replaced
        CHECK (replaced_by_token_id IS NULL OR replaced_by_token_id <> id),

    CONSTRAINT chk_refresh_tokens_consumption_replacement
        CHECK (
            (consumed_at IS NULL AND replaced_by_token_id IS NULL)
            OR
            (consumed_at IS NOT NULL AND replaced_by_token_id IS NOT NULL)
        )
);

CREATE INDEX idx_refresh_tokens_user_id
    ON refresh_tokens(user_id);

CREATE INDEX idx_refresh_tokens_family_id
    ON refresh_tokens(family_id);

CREATE INDEX idx_refresh_tokens_expires_at
    ON refresh_tokens(expires_at);
