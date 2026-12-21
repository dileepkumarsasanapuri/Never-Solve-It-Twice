# Design Review Checklist

**Status:** OPEN — implementation authorization not granted. v0.4.0 resolves the five remaining edge cases and records the selected identity, authorization, provider, database, benchmark, evidence, and retention decisions.

## Product and scope
- [ ] Problem, users, and three-developer journey accepted.
- [ ] MVP/non-goals accepted.
- [ ] Reuse feedback definition and success metrics accepted.

## Architecture
- [ ] C4 levels 1–4 and sequence diagrams reviewed for consistent sync/async semantics.
- [ ] Modular monolith accepted.
- [ ] PostgreSQL source of truth; pgvector + FTS initial retrieval accepted.
- [ ] Provider ports and future migration constraints understood.
- [ ] Deterministic orchestration and deterministic MVP applicability evaluator accepted.

## Workflow and state contracts
- [ ] Canonical Issue, Resolution, Learning, Indexing, Retrieval, and AnalysisExecution enums accepted.
- [ ] Allowed state transitions and terminal-state behavior accepted.
- [ ] AI learning draft is async (`202`); manual draft is sync (`201`) accepted.
- [ ] Human approval before normal retrieval accepted.
- [ ] Distinct proposer/reviewer policy accepted.
- [ ] Supersede/revoke and immediate retrieval suppression accepted.
- [ ] Execution lease recovery, cancellation race, outbox retries, idempotency, and reconciliation accepted.

## Data and retrieval
- [ ] ER model includes users, outbox, feedback, refresh tokens, membership capability fields, and all tenant columns.
- [ ] `learning_proposals` and `learnings` are one aggregate/table/UUID accepted.
- [ ] Optimistic `version` and content `revision` semantics accepted.
- [x] Project-only retrieval scope for MVP confirmed; no cross-project or organization-wide inheritance.
- [ ] pgvector dimensions/model/index strategy verified for selected embedding provider; PostgreSQL 16/17 + pgvector >= 0.8.0 target recorded.
- [ ] Hybrid search and applicability benchmark plan accepted.
- [x] MVP evidence is structured text + external references only; retention and PII tombstoning defaults specified.

## API and security
- [ ] API routes for application-managed authentication, membership management, audit query, learning detail/search/edit/resubmit/supersede, and feedback accepted.
- [x] Application-managed auth selected; refresh rotation, family revocation, logout, and 30-day token purge specified.
- [x] Organization/project permission matrix finalized; ORG_ADMIN has no implicit project access; project membership has base role + independent `can_review` capability.
- [ ] Cross-tenant, IDOR, reviewer separation, and token-revocation tests accepted.
- [ ] Redaction, provider data handling, prompt-injection boundaries, and no-tool policy accepted.
- [ ] Feedback idempotency and visibility policy accepted.

## Operations
- [ ] OpenAPI request/response contracts finalized.
- [ ] PostgreSQL 16/17 + pgvector >= 0.8.0 compatibility and filtered HNSW iterative-scan behavior tested in CI.
- [ ] Gemini cloud / Ollama local provider adapters selected; exact model IDs, embedding model, timeout/rate-limit/cost limits still require Phase 1/5 validation.
- [ ] Backup/restore, observability, lease recovery, and operator replay plan accepted.

## v0.4.0 edge-case resolutions

- Reviewer cannot PATCH a `PENDING_REVIEW` proposal; reviewer uses `request-changes`. The proposer must PATCH at least one content field while in `CHANGES_REQUESTED` (transitioning to `DRAFT`), then call submit from `DRAFT`; direct resubmission from `CHANGES_REQUESTED` is rejected.
- Analysis preserves `pre_analysis_status` (`OPEN` or `REOPENED`) on failure/cancel; only one `QUEUED`/`RUNNING` issue-analysis execution per issue; duplicate request returns `409` with existing execution ID.
- ER diagram includes `RESOLUTIONS` → `AGENT_EXECUTIONS` for `LEARNING_DRAFT`.
- Outbox idempotency key has non-null `embedding_model_id`; reserved `NONE` is used for model-independent events such as `DEACTIVATE`.
- Knowledge Center `/learnings` hardcodes `APPROVED`; lifecycle filters cannot be overridden by ordinary callers.

## Sign-off

- Product: `PENDING`
- Backend: `PENDING`
- Security/privacy: `PENDING`
- Operations: `PENDING`
- Implementation authorization: `NOT GRANTED`
