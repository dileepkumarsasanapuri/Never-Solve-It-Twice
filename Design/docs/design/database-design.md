# Database and Retrieval Design

**Status:** Revised v0.4.0 proposal. PostgreSQL is the canonical source of truth.

## 1. Storage decision

Target PostgreSQL 16 or 17 with pgvector >= 0.8.0 (for example, a pinned `pgvector/pg16` image when that exact tag is verified in CI). Enable the `vector` extension through a Flyway migration. pgvector 0.8.0+ iterative index scans are required for filtered HNSW retrieval evaluation; test `SET LOCAL hnsw.iterative_scan = relaxed_order` with project predicates. PostgreSQL 15+ supports `UNIQUE NULLS NOT DISTINCT`, but this design avoids nullable idempotency-key columns by using a non-null sentinel. Canonical domain records, workflow state, audit, outbox, and retrieval projections live in the same database for the MVP. `tsvector` full-text search supplements vector similarity. Embeddings are projections, never the authoritative learning content.

## 2. Canonical tables

- Identity/tenant: `users`, `organizations`, `organization_memberships`, `projects`, `project_memberships`; `refresh_tokens` (required for application-managed authentication).
- Work: `issues`, `resolutions`, `verification_records`, `agent_executions`.
- Knowledge: `learning_proposals` (one aggregate/UUID across draft, review, and approved lifecycle), `learning_reviews`, `learning_feedback`, `knowledge_embeddings`.
- Reliability/security: `outbox_events`, `audit_events`.

## 3. ER diagram

```mermaid
erDiagram
  USERS ||--o{ ORGANIZATION_MEMBERSHIPS : joins
  ORGANIZATIONS ||--o{ ORGANIZATION_MEMBERSHIPS : has
  ORGANIZATIONS ||--o{ PROJECTS : owns
  USERS ||--o{ PROJECT_MEMBERSHIPS : joins
  PROJECTS ||--o{ PROJECT_MEMBERSHIPS : grants
  USERS ||--o{ ISSUES : creates
  ORGANIZATIONS ||--o{ ISSUES : scopes
  PROJECTS ||--o{ ISSUES : contains
  ISSUES ||--o{ RESOLUTIONS : has
  USERS ||--o{ RESOLUTIONS : authors
  RESOLUTIONS ||--o{ VERIFICATION_RECORDS : verified_by
  USERS ||--o{ VERIFICATION_RECORDS : verifies
  RESOLUTIONS ||--o{ LEARNING_PROPOSALS : source_for
  USERS ||--o{ LEARNING_PROPOSALS : proposes
  LEARNING_PROPOSALS ||--o{ LEARNING_REVIEWS : reviewed_in
  USERS ||--o{ LEARNING_REVIEWS : reviews
  LEARNING_PROPOSALS ||--o{ LEARNING_FEEDBACK : receives
  USERS ||--o{ LEARNING_FEEDBACK : submits
  ISSUES ||--o{ LEARNING_FEEDBACK : context_for
  LEARNING_PROPOSALS ||--o{ KNOWLEDGE_EMBEDDINGS : indexed_as
  ISSUES ||--o{ AGENT_EXECUTIONS : analyzed_by
  RESOLUTIONS ||--o{ AGENT_EXECUTIONS : learning_draft_for
  USERS ||--o{ AGENT_EXECUTIONS : requests
  ORGANIZATIONS ||--o{ OUTBOX_EVENTS : owns
  ORGANIZATIONS ||--o{ AUDIT_EVENTS : records
  USERS ||--o{ AUDIT_EVENTS : acts
  USERS ||--o{ REFRESH_TOKENS : owns
```

`outbox_events` is organization-scoped and references aggregate type/ID/revision rather than requiring a polymorphic FK. All user actor relationships are nullable only where system-generated events are valid; preserve actor type and actor ID for system actions.

## 4. Tenant and ownership columns

Every tenant-owned row carries `organization_id`; project-owned rows also carry `project_id`. This includes `issues`, `resolutions`, `verification_records`, `learning_proposals`, `learning_reviews`, `learning_feedback`, `agent_executions`, `knowledge_embeddings`, `outbox_events`, and project-scoped `audit_events`. Use composite unique keys and foreign keys such as `(project_id, organization_id)` to prevent cross-tenant references.

Key columns (not exhaustive):

- `users`: `id`, normalized unique email, `password_hash` (Argon2id; BCrypt fallback only if required), display name, account status, anonymized/tombstoned timestamp, created/updated timestamps.
- `project_memberships`: `id`, organization/project/user IDs, base `role` (`PROJECT_MAINTAINER`, `PROJECT_CONTRIBUTOR`, `PROJECT_VIEWER`), `can_review BOOLEAN NOT NULL DEFAULT FALSE`, membership status, timestamps; enforce unique `(project_id, user_id)` and project/organization composite FK. `PROJECT_VIEWER` cannot have `can_review=true`.
- `issues`: `id`, `organization_id`, `project_id`, `created_by`, title/description, component, error signature, environment/version, `status`, `version`, timestamps.
- `resolutions`: `id`, `organization_id`, `project_id`, `issue_id`, `author_id`, actual change summary/steps, `status`, `version BIGINT NOT NULL DEFAULT 0`, timestamps.
- `verification_records`: `id`, `organization_id`, `project_id`, `resolution_id`, `verifier_id`, method, outcome, evidence reference, verified timestamp.
- `learning_proposals`: `id`, `organization_id`, `project_id`, `source_resolution_id`, `proposer_id`, canonical content fields, `lifecycle_status`, `indexing_status`, `revision`, `version BIGINT NOT NULL DEFAULT 0`, `supersedes_learning_id`, `superseded_by_learning_id`, reviewer/approval/revocation metadata, timestamps. One UUID remains stable through all lifecycle stages.
- `learning_reviews`: `id`, tenant/project IDs, learning ID, reviewer ID, action, comments, proposal revision reviewed, timestamp.
- `learning_feedback`: `id`, tenant/project IDs, learning ID/revision, issue ID, user ID, feedback type, optional comment/outcome, created/updated timestamps. Unique `(learning_id, issue_id, user_id)`; user updates their own feedback instead of creating duplicates.
- `agent_executions`: `id`, `organization_id`, `project_id`, `execution_type` (`ISSUE_ANALYSIS` or `LEARNING_DRAFT`), nullable `issue_id` and nullable `resolution_id` (exactly one context FK is populated according to type), `requested_by`, status, `pre_analysis_status` (for issue-analysis restoration), lease owner/expiry/heartbeat, attempt, cancellation_requested_at, started/finished timestamps, redacted result/error category, `version`. Add a partial unique index on `issue_id` where execution type is `ISSUE_ANALYSIS` and status is `QUEUED` or `RUNNING`, ensuring one active analysis per issue.
- `knowledge_embeddings`: `id`, tenant/project IDs, learning ID, learning revision, embedding model ID/dimensions, vector, content hash, `tsvector` search document, indexing status, indexed timestamp. Unique `(learning_id, learning_revision, embedding_model_id)`.
- `outbox_events`: `id`, organization_id, optional project_id, aggregate type/ID/revision, event type, `embedding_model_id NOT NULL` (concrete model for embedding jobs; reserved `NONE` for model-independent events such as `DEACTIVATE`), JSON payload (no secrets), attempts, next attempt, lease owner/expiry, processed timestamp, last error category. Unique idempotency key `(aggregate_id, aggregate_revision, embedding_model_id, event_type)`; do not use NULL for this key.
- `audit_events`: actor ID/type, tenant/project IDs, action, target type/ID, timestamp, correlation ID, redacted metadata.
- `refresh_tokens` (required): user ID, token hash, family ID, issued/expiry/revoked timestamps, replaced-by token ID, reuse-detected timestamp, device/session metadata. Never store raw refresh tokens; purge expired/revoked rows after 30 days.

## 5. Canonical lifecycle enums

Use the exact enum names and transitions in `../operations/reliability.md`. Do not add a second `ACTIVE` learning lifecycle status: `APPROVED` is the lifecycle state; `is_retrievable` is derived from approval, no revocation/supersession, current revision, and index readiness. Indexing state is a separate enum.

## 6. Integrity and concurrency

- UUID primary keys; timestamps stored in UTC.
- `version BIGINT NOT NULL DEFAULT 0` on mutable aggregates (`issues`, `resolutions`, `learning_proposals`, `agent_executions`); JPA optimistic locking maps to this column.
- `revision INT NOT NULL DEFAULT 1` on learning content; increment on every accepted content edit. Embedding projection must match this revision.
- A learning cannot be submitted for review without a source resolution and at least one successful verification record.
- Approval requires reviewer distinct from proposer and captures the exact revision reviewed.
- Approval and outbox insert happen in one database transaction.
- Supersede/deactivate state changes and audit event insert happen in one transaction; old learning is excluded from search immediately.
- Feedback is unique per `(learning_id, issue_id, user_id)` and can be updated by the submitting user.

## 7. pgvector and hybrid search

- Verify selected PostgreSQL image/managed service includes compatible pgvector extension.
- Select embedding dimensions only after selecting/testing the embedding model; enforce dimension/model identity.
- Evaluate HNSW vs IVFFlat using representative data and supported extension version; do not choose by assumption.
- Maintain lexical `tsvector` for exact error codes, identifiers, class names, and stack fragments.
- Apply tenant, authorized project IDs, `lifecycle_status='APPROVED'`, current revision, and not-superseded/not-revoked predicates inside SQL before returning results.
- Index rows are projections. Stale vector rows cannot override canonical relational lifecycle predicates.
- Benchmark filtered recall and query plans under realistic tenant distributions; never retrieve globally and filter only in application memory.

## 8. Indexing consistency

Indexing status enum: `PENDING`, `PROCESSING`, `INDEXED`, `RETRYING`, `FAILED`, `STALE`. Approval remains durable even when indexing fails. Outbox event key is `(aggregate_id, aggregate_revision, embedding_model_id, event_type)` with non-null `embedding_model_id`; use reserved `NONE` for model-independent event types such as deactivation. The application rejects `NONE` as an actual model ID. A worker uses leases and idempotent upsert; reconciliation finds approved, non-superseded, non-revoked current revisions missing a successful index. If vector generation is unavailable at query time, return `MEMORY_UNAVAILABLE`; lexical-only fallback is a separately configured and explicitly labeled degraded mode.

## 9. Retention, evidence, and account deletion (MVP defaults)

- Verification evidence is structured text plus external reference metadata only (for example CI run URL, commit SHA, test summary). No binary uploads, S3, or object storage in MVP. Validate URLs and redact embedded credentials/query secrets.
- `refresh_tokens`: purge expired/revoked token rows after 30 days.
- `agent_executions`: retain redacted summaries/results for 90 days by default; project-configured shorter/longer windows may be added with explicit policy and cost review.
- `knowledge_embeddings`: revoked learning rows are excluded from SQL retrieval immediately; delete physical embedding rows asynchronously within 24 hours. Superseded projections are also suppressed immediately and cleaned asynchronously.
- `audit_events` and approved/superseded learning records are retained for institutional auditability, subject to applicable law and organization policy. Do not cascade-delete historical knowledge when a user leaves.
- User deletion/departure anonymizes or tombstones user PII (`users`) and preserves referential integrity, learning history, and audit events. Keep actor IDs as tombstoned references with a non-identifying display label.
- Define backup expiration and deletion propagation before production with real customer data; backup retention must not silently contradict the deletion policy.
