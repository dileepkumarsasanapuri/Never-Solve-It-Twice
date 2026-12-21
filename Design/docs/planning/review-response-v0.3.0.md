> Historical v0.3.0 review response. Authentication, permissions, provider, database target, retention, and remaining edge cases were superseded by [review-response-v0.4.0.md](review-response-v0.4.0.md).

# Design Review Response — v0.3.0

**Purpose:** Resolve the five targeted contract, schema, enum, and diagram consistency findings raised against v0.2.0.

## A. API endpoints and tables

- Added `learning_feedback` with one feedback record per `(learning_id, issue_id, user_id)`, including update/idempotency semantics and feedback categories.
- Added learning proposal detail, edit, submit/resubmit, Knowledge Center search, learning detail, supersede, revoke/deactivate, and reuse-feedback endpoints.
- Defined `learning_proposals` as the single canonical aggregate/table/UUID. The API uses `/learning-proposals` during drafting/review and `/learnings` for approved knowledge; the identifier does not change at approval.
- Added organization/project membership list/add/update/remove routes and organization/project audit query routes.
- Added conditional `/auth/refresh` and `/auth/logout` contracts for application-managed authentication. `refresh_tokens` is conditional on that auth mode and stores hashes only. Managed OIDC does not duplicate provider refresh-token storage.
- Normalized project creation to `POST /organizations/{organizationId}/projects`; removed the ambiguous root `POST /projects` route.

## B. Canonical state machines

- `reliability.md` is the normative enum and transition contract for Issue, Resolution, Learning, Indexing, AnalysisExecution, and Retrieval.
- Removed `ACTIVE` as a learning lifecycle status. `APPROVED` is the lifecycle state; retrieval eligibility is derived from approval, revocation/supersession state, authorized scope, and current index revision.
- Standardized indexing to `PENDING`, `PROCESSING`, `INDEXED`, `RETRYING`, `FAILED`, `STALE`.
- Added Issue and Resolution transitions, cancellation endpoint semantics, cooperative cancellation, and stale `RUNNING` execution lease recovery.

## C. Database and ER model

- Added `outbox_events` and `learning_feedback` to the ER diagram.
- Added user relationships for issues, resolutions, verification records, learning proposals, agent executions, audit events, feedback, and refresh tokens.
- Explicitly added tenant/project ownership columns to verification records, agent executions, feedback, embeddings, and other tenant-owned rows.
- Added optimistic `version` fields to mutable aggregates and content `revision` to learning proposals.
- Added `execution_type` and optional issue/resolution context to `agent_executions`, so learning-draft workflows are represented as well as issue analysis.

## D. Architecture and sequence diagrams

- Level 3 now shows review committing approval/outbox data to PostgreSQL and the index worker polling/claiming asynchronously using dotted arrows.
- Added audit edges from Identity, Project, Knowledge, Review, Issue, and Feedback services.
- Learning draft generation is explicitly asynchronous (`202` with execution ID); a proposal ID is returned only after persistence. Manual draft creation is synchronous (`201`).
- Issue analysis sequence routes LLM work through Debugging Capability, not directly from the orchestrator.
- Added embedding-provider outage handling and `MEMORY_UNAVAILABLE` semantics, including optional clearly labeled lexical-only fallback.
- Applicability evaluation is deterministic/rule-based in MVP; an LLM does not decide applicability.

## Remaining Phase 0 decisions

These changes resolve documentation inconsistencies; they do not imply sign-off. Still required:
1. Select managed OIDC or application-managed authentication.
2. Finalize organization/project role and capability matrix.
3. Confirm project-only knowledge scope and whether organization-wide sharing is deferred.
4. Select chat/embedding provider, model, region, retention, and cost limits.
5. Verify PostgreSQL/pgvector version and benchmark filtered hybrid retrieval.
6. Finalize retention/deletion, evidence storage, and backup policy.
7. Review threat model, API OpenAPI schemas, and operational limits.

**Phase 0 remains OPEN. Feature implementation is not authorized by this review response.**
