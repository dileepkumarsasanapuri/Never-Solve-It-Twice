-- =========================================================
-- V13: Enforce at most one active learning proposal per
--      source resolution (allows new proposals after
--      REJECTED, REVOKED, or SUPERSEDED)
-- =========================================================

CREATE UNIQUE INDEX uk_learning_proposals_active_source_resolution
    ON learning_proposals (source_resolution_id)
    WHERE lifecycle_status IN (
        'DRAFT',
        'PENDING_REVIEW',
        'CHANGES_REQUESTED',
        'APPROVED'
    );
