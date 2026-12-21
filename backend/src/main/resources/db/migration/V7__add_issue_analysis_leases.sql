-- =========================================================
-- V7: Add ownership and lease information to issue analyses
-- =========================================================

ALTER TABLE issue_analyses
    ADD COLUMN claim_token UUID,
    ADD COLUMN lease_expires_at TIMESTAMPTZ;

-- Efficiently locate processing analyses whose leases have expired.
CREATE INDEX idx_issue_analyses_expired_leases
    ON issue_analyses (lease_expires_at)
    WHERE status = 'PROCESSING';