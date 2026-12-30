-- =========================================================
-- V11: Bound automatic lease recovery for issue analyses
-- =========================================================

ALTER TABLE issue_analyses
    ADD COLUMN lease_recovery_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE issue_analyses
    ADD CONSTRAINT chk_issue_analyses_lease_recovery_count
        CHECK (lease_recovery_count >= 0);
