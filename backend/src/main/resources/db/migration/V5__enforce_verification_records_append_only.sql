-- =========================================================
-- V5: Enforce append-only verification records
-- =========================================================

CREATE OR REPLACE FUNCTION prevent_verification_record_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION
        'Verification records are append-only. UPDATE and DELETE are prohibited.'
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_verification_records_append_only
BEFORE UPDATE OR DELETE
ON verification_records
FOR EACH ROW
EXECUTE FUNCTION prevent_verification_record_mutation();