# Project Task Tracker

**Design baseline:** v0.4.1 proposal; formal design sign-off remains open.
**Implementation status:** Backend implementation in progress.
**Last updated:** 2026-12-21

The original design-only status is superseded. Implementation evidence is recorded below. A phase remains IN PROGRESS until its exit evidence is satisfied; the presence of source files or tests alone does not establish phase completion.

## Phase status

| Phase | Status | Current implementation evidence | Remaining exit evidence |
|---|---|---|---|
| 0. Design sign-off | IN PROGRESS | v0.4.1 design and review clarifications recorded | Accepted review checklist, resolved or explicitly deferred blocking decisions, remaining validation and formal approval |
| 1. Foundation | IN PROGRESS | Spring Boot application, common error handling, PostgreSQL configuration, Flyway migrations V1–V7, Docker Compose and backend test structure | CI pipeline, verified deployment compatibility, health checks and complete foundation acceptance evidence |
| 2. Identity/access | IN PROGRESS | Registration, login, JWT authentication, refresh-token rotation/revocation, login throttling, organizations, projects, memberships and authorization | Complete membership/audit acceptance, remaining API contract checks and cross-tenant/project security evidence |
| 3. Issues/resolutions | IN PROGRESS | Issue APIs, resolution lifecycle, verification evidence, append-only verification records and integration tests | Full domain transition and audit acceptance evidence |
| 4. Knowledge lifecycle | NOT STARTED | No learning lifecycle implementation confirmed | Proposal creation, reviewer workflow, approval, rejection, request changes, versioning, superseding and revocation |
| 5. Retrieval | NOT STARTED | No embedding/indexing or hybrid retrieval implementation confirmed | Embedding adapter, redaction, pgvector projection, FTS, authorized hybrid retrieval, applicability and provenance |
| 6. Workflows/AI | IN PROGRESS | Chat model port and adapter, issue-analysis API and lifecycle, background worker, database-backed claiming, leases, heartbeats, recovery, bounded concurrency, failure handling and worker operations documentation | Retrieval-integrated investigation, structured debugging workflow, transactional outbox/indexing, retries, idempotency, reconciliation and learning extraction |
| 7. Frontend | NOT STARTED | No frontend implementation confirmed | Authentication, project selection, issue workflow, analysis results, resolution, knowledge center and reviewer queue |
| 8. Quality/demo | IN PROGRESS | Backend unit and integration test suites exist, including Testcontainers-based integration tests | Synthetic benchmark, retrieval comparisons, security/reliability failure-injection evidence, repeatable demo and documented acceptance results |

## Current design decisions

The following decisions belong to the v0.4.1 design baseline. They remain subject to the outstanding formal design sign-off and validation items.

- Modular monolith.
- PostgreSQL as the source of truth.
- pgvector + PostgreSQL FTS as the proposed initial retrieval approach.
- Meko: optional future adapter, not an MVP dependency.
- Authentication: application-managed; opaque rotating refresh tokens, hashed at rest.
- Authorization: explicit organization/project roles; ORG_ADMIN has no implicit project data access.
- Knowledge scope: project-only; no organization-wide inheritance.
- Designed AI provider strategy: Gemini cloud inference and Ollama local development; provider ports remain replaceable.
- Database target: PostgreSQL 16/17 + pgvector >= 0.8.0; verify exact image and iterative HNSW scans in CI.
- Evidence: structured text + external reference metadata only; no binary uploads in MVP.
- Retention: refresh tokens 30 days post-expiry/revocation; redacted executions 90 days; revoked embeddings physically deleted within 24 hours; preserve approved/superseded learnings and audit via user PII tombstoning.
- Human approval: required before normal retrieval.
- Outbox: required for asynchronous embedding/indexing.
- Autonomous code changes: excluded from MVP.
- Learning proposal and approved learning: one aggregate/table/UUID.
- Feedback: one row per learning/issue/user; updates are idempotent.
- Applicability: deterministic rules in MVP; no LLM-based applicability decision.
- Learning draft generation: async 202; manual draft creation: sync 201.

## Current implementation baseline

### Backend foundation

- Java 21 and Spring Boot application.
- Maven wrapper and backend build configuration.
- Common API error response and exception handling.
- PostgreSQL persistence and Flyway migrations V1–V7.
- Docker Compose configuration exists.
- Test source structure exists for common, identity and issue modules.

### Identity and access

- User registration and authentication.
- Password hashing and JWT access tokens.
- Refresh-token rotation, reuse handling and revocation.
- Login-attempt throttling.
- Organization and project entities and APIs.
- Organization/project membership and authorization rules.

### Issues and resolutions

- Issue creation and retrieval.
- Resolution records and lifecycle transitions.
- Verification outcomes and evidence.
- Append-only verification-record enforcement.
- Integration tests for issue and resolution workflows.

### AI issue analysis

- Chat model port and OpenAI-compatible adapter.
- Issue-analysis API and persisted lifecycle.
- Database-backed worker claiming using PostgreSQL SKIP LOCKED.
- Claim ownership, leases, heartbeat renewal and expired-lease recovery.
- Bounded concurrency and executor rejection handling.
- Failure handling and shutdown coordination.
- Execution, worker and heartbeat logging.
- Issue-analysis worker operational documentation.

### Implementation/design differences requiring reconciliation

1. The design selects Gemini for cloud inference and Ollama for local development. The current backend has an OpenAI-compatible chat adapter with Groq-compatible configuration defaults. The final provider strategy and its validation are still open.
2. The reliability design uses a canonical execution state named RUNNING, while the implemented issue-analysis entity uses PROCESSING. Reconcile the terminology and lifecycle mapping before treating the design and implementation contracts as aligned.
3. The implemented issue-analysis worker is not the complete planned agent workflow. Retrieval, learning extraction, indexing and the end-to-end issue-to-knowledge journey remain outstanding.
4. The existence of migrations V1–V7 confirms persistence implementation has progressed, but does not by itself prove the complete database design or deployment acceptance criteria.

## Remaining validation items

1. Select exact Gemini chat model and exact Ollama local model; test structured output, latency, context limits and cost.
2. Select embedding provider/model and dimensions; benchmark Recall@5, precision@5, abstention and filtered HNSW behavior.
3. Pin and CI-verify exact PostgreSQL 16/17 + pgvector >= 0.8.0 image/tag/digest.
4. Finalize email verification/invitation delivery approach or explicitly demo a controlled admin-issued invitation flow.
5. Confirm legal/privacy requirements and backup expiry before any real organizational data is used.
6. Complete OpenAPI schemas, migration DDL, threat review and restore/replay runbooks.
7. Reconcile current AI provider configuration and execution-state terminology with the design baseline.

## Work log

| Date | Change | Reason |
|---|---|---|
| 2026-12-17 | Initial design pack created | Establish design-first process |
| 2026-12-17 | Architecture redesigned around PostgreSQL + pgvector | Remove mandatory Meko dependency; simplify consistency and authorization |
| 2026-12-17 | v0.3.0 contract/schema/state-machine consistency pass | Add feedback, complete API lifecycle, canonical enums, execution recovery, ER ownership and align async diagrams |
| 2026-12-17 | v0.4.0 decision and edge-case pass | Lock application-managed auth, scoped role matrix, project-only visibility, Gemini/Ollama, PostgreSQL/pgvector target, retention/evidence; resolve five contract edge cases |
| 2026-12-17 | v0.4.1 review clarification pass | Clarify proposal resubmission transition and correct sequence, numbering, wording and changelog order |
| 2026-12-21 | Reconciled planning status with backend implementation inventory | Replace obsolete design-only status with evidence-based phase statuses |
| 2026-12-21 | Recorded backend migrations V1–V7 and existing source/test modules | Make implementation progress and remaining acceptance evidence visible |
| 2026-12-21 | Recorded AI provider and execution-state discrepancies | Prevent implementation/design divergence from being silently treated as approved |

## Change control

For each material change record rationale, affected docs/diagrams, data/API compatibility, security/operational impact and approval.

Update this tracker whenever a phase or decision changes. Mark a phase COMPLETE only when its stated exit evidence has been demonstrated and recorded. Keep implementation presence, test execution and acceptance evidence distinct.
