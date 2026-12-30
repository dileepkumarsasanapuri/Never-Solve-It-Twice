-- =========================================================
-- V12: Add trigger-maintained GIN full-text search index
--      for approved, indexed learning proposals
--
-- Using a trigger-maintained tsvector column avoids the
-- PostgreSQL IMMUTABLE restriction on array_to_string(...)
-- and eliminates per-row to_tsvector recomputation.
-- =========================================================

ALTER TABLE learning_proposals
    ADD COLUMN search_vector tsvector;

CREATE OR REPLACE FUNCTION update_learning_proposal_search_vector()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.search_vector := to_tsvector(
        'simple',
        concat_ws(
            ' ',
            NEW.problem,
            NEW.symptoms,
            NEW.component,
            NEW.root_cause,
            NEW.resolution_steps,
            NEW.preconditions,
            NEW.verification,
            NEW.limitations,
            NEW.rollback,
            array_to_string(NEW.affected_versions, ' '),
            array_to_string(NEW.tags, ' ')
        )
    );
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_learning_proposals_search_vector
BEFORE INSERT OR UPDATE OF
    problem,
    symptoms,
    component,
    root_cause,
    resolution_steps,
    preconditions,
    verification,
    limitations,
    rollback,
    affected_versions,
    tags
ON learning_proposals
FOR EACH ROW
EXECUTE FUNCTION update_learning_proposal_search_vector();

UPDATE learning_proposals
SET search_vector = to_tsvector(
    'simple',
    concat_ws(
        ' ',
        problem,
        symptoms,
        component,
        root_cause,
        resolution_steps,
        preconditions,
        verification,
        limitations,
        rollback,
        array_to_string(affected_versions, ' '),
        array_to_string(tags, ' ')
    )
);

ALTER TABLE learning_proposals
    ALTER COLUMN search_vector SET NOT NULL;

CREATE INDEX idx_learning_proposals_search_vector
    ON learning_proposals
    USING GIN (search_vector)
    WHERE lifecycle_status = 'APPROVED'
      AND indexing_status = 'INDEXED'
      AND revoked_at IS NULL
      AND superseded_by_learning_id IS NULL;
