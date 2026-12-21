# Changelog

## 0.4.1 — Review clarifications

- Clarified that a proposer must PATCH a `CHANGES_REQUESTED` proposal with a content change to return it to `DRAFT`, then submit it from `DRAFT`; direct resubmission is rejected.
- Corrected the knowledge-publishing sequence to show reviewers retrieving proposal detail and then choosing `request-changes` or `approve`.
- Fixed security section numbering, refresh-token wording, work-log version label, and changelog ordering.

## 0.4.0 — Phase 0 decision lock and edge-case corrections

- Selected application-managed authentication with hashed rotating refresh tokens and family revocation.
- Locked organization/project role matrix, least-privilege project access, and project-only knowledge visibility.
- Selected Gemini for cloud LLM inference and Ollama for local development behind provider ports.
- Set PostgreSQL 16/17 + pgvector >= 0.8.0 target and filtered HNSW iterative-scan validation.
- Resolved reviewer edit ownership, reopened issue restoration, duplicate analysis conflict semantics, ER edge, non-null outbox idempotency key, and lifecycle query authorization.
- Specified benchmark release gates, text/reference-only verification evidence, retention, embedding deletion, and user PII tombstoning.

## 0.3.0 — 2026-12-17

- Added reuse feedback API and persistence model.
- Completed learning proposal/detail/search/edit/resubmit/supersede/revoke API lifecycle.
- Added membership management, audit reads, and conditional refresh/logout contracts.
- Standardized domain and indexing state machines; removed ambiguous `ACTIVE` lifecycle state.
- Defined Issue and Resolution transitions, execution cancellation, and stale worker recovery.
- Completed ER ownership/actor relationships, outbox representation, and optimistic versioning.
- Aligned async learning draft generation and asynchronous outbox/index worker diagrams.
- Added `MEMORY_UNAVAILABLE` degraded retrieval path and clarified deterministic MVP applicability evaluation.
- Phase 0 remains open; no feature implementation has started.

## 0.2.0 — 2026-12-17

- Rebased the MVP on PostgreSQL + pgvector + PostgreSQL full-text search.
- Introduced provider ports and removed mandatory Meko dependency.
