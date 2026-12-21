# Implementation Roadmap

**Design baseline:** v0.4.1 proposal; formal design sign-off remains open.
**Implementation status:** Backend implementation in progress.
**Last updated:** 2026-12-21.

Implementation checkboxes indicate that the corresponding work has been implemented to the extent described. They do not independently establish phase acceptance. A phase remains open until its exit criteria have been demonstrated and recorded.

## Phase 0 — Design sign-off

- [ ] Review product scope and the three-developer journey.
- [ ] Approve the modular monolith and PostgreSQL 16/17 + pgvector >= 0.8.0 decision.
- [x] Record organization/project role model, independent `can_review` capability, project-only visibility, and no implicit `ORG_ADMIN` project access.
- [x] Select application-managed authentication and refresh-token rotation/revocation contract.
- [ ] Confirm PostgreSQL/pgvector deployment compatibility, including filtered HNSW iterative scans.
- [x] Record Gemini cloud LLM and Ollama local development as the designed provider strategy, with replaceable provider ports.
- [ ] Select exact chat and embedding model IDs/dimensions; verify data handling, cost, latency, and API contracts.
- [ ] Reconcile the designed Gemini/Ollama provider strategy with the current OpenAI-compatible chat adapter and Groq-compatible configuration defaults.
- [ ] Reconcile canonical execution state terminology (`RUNNING`) with the implemented issue-analysis state (`PROCESSING`).
- [ ] Finalize schema, canonical state transitions, and API OpenAPI contract, including feedback, membership, audit, and token lifecycle.
- [x] Record MVP evidence and retention defaults, redaction, audit, and user PII tombstoning requirements.
- [ ] Complete threat review and validate legal/backup deletion requirements.
- [ ] Accept review checklist and ADRs.

**Exit:** All blocking design decisions are resolved or explicitly deferred with an owner. Formal design approval is recorded.

## Phase 1 — Foundation and persistence

- [x] Create Java 21 Spring Boot Maven application.
- [x] Add package-by-feature structure for common, identity, issue, organization, and project modules.
- [x] Configure PostgreSQL persistence and local Docker Compose.
- [x] Add Flyway migrations V1–V7, including pgvector, identity/project, refresh tokens, issues/resolutions/verification records, append-only verification enforcement, issue analysis, and issue-analysis leases.
- [x] Add common API error response and exception handling.
- [ ] Complete correlation-ID behavior and verify its API/logging contract.
- [ ] Verify PostgreSQL/pgvector deployment compatibility and filtered HNSW iterative scans.
- [ ] Add CI build and automated integration-test execution.
- [ ] Add and verify application health checks and deployment-readiness behavior.

**Exit:** Application starts in the target environment; migrations run reliably; CI validates PostgreSQL/pgvector integration and foundation acceptance checks pass.

## Phase 2 — Identity and access

- [x] Implement registration and login with Argon2id password hashing.
- [x] Implement short-lived JWT access-token authentication.
- [x] Implement rotating refresh tokens, hashed token storage, reuse handling, logout, and revocation.
- [x] Implement login-attempt throttling.
- [x] Implement organization and project entities and APIs.
- [x] Implement organization/project membership and authorization rules, including project-level review capability.
- [x] Add authentication and authorization unit/integration tests.
- [ ] Complete membership CRUD and audit-query acceptance.
- [ ] Complete cross-tenant/project and IDOR security evidence.
- [ ] Verify all API and repository access paths enforce the intended scope.

**Exit:** Unauthorized access is blocked consistently across APIs and database queries. Identity, membership, token lifecycle, and security acceptance evidence is recorded.

## Phase 3 — Issues and resolutions

- [x] Implement issue creation and retrieval APIs.
- [x] Implement resolution records and lifecycle transitions.
- [x] Implement verification outcomes and evidence.
- [x] Enforce append-only verification-record behavior.
- [x] Add issue and resolution integration tests, including authorization and lifecycle scenarios.
- [ ] Complete domain transition and audit acceptance.
- [ ] Verify the complete issue-to-resolution-to-verification contract against the approved design.

**Exit:** Actual fixes are persisted separately from AI output and have verifiable evidence. Domain transitions and audit behavior satisfy the accepted contract.

## Phase 4 — Knowledge lifecycle

- [ ] Implement learning proposal model and draft extraction interface.
- [ ] Implement reviewer queue and approve/reject/request-changes workflow.
- [ ] Enforce distinct proposer/reviewer and source verification.
- [ ] Implement optimistic versioning and content revisions.
- [ ] Implement edit/resubmit, supersede, and revoke/deactivate behavior.
- [ ] Add lifecycle, authorization, concurrency, and audit tests.

**Exit:** Only valid approved learnings can become indexable. Proposal and reviewer lifecycle acceptance evidence is recorded.

## Phase 5 — Retrieval foundation

- [ ] Select embedding provider/model and dimensions.
- [ ] Implement embedding adapter and redaction.
- [ ] Add pgvector projection and PostgreSQL full-text search.
- [ ] Implement hybrid retrieval and ranking.
- [ ] Add authorized SQL filtering and query-plan tests.
- [ ] Add deterministic applicability evaluator and provenance response.
- [ ] Add retrieval quality and authorization tests.

**Exit:** Approved test learnings can be retrieved by paraphrased queries within project scope, with authorization and provenance verified.

## Phase 6 — Durable workflows and AI

### Implemented foundation

- [x] Add chat model port and OpenAI-compatible chat adapter.
- [x] Add persisted issue-analysis records and API lifecycle.
- [x] Add background issue-analysis worker.
- [x] Implement database-backed work claiming using PostgreSQL `SKIP LOCKED`.
- [x] Implement claim ownership, leases, heartbeat renewal, and expired-lease recovery.
- [x] Add bounded worker concurrency and executor rejection handling.
- [x] Add failure handling and shutdown coordination.
- [x] Add execution, worker, and heartbeat logging.
- [x] Document issue-analysis worker operations.

### Remaining workflow implementation

- [ ] Resolve the designed and implemented AI provider configuration discrepancy.
- [ ] Reconcile execution-state terminology and lifecycle mapping.
- [ ] Add the agent execution record and orchestrator contract.
- [ ] Integrate authorized knowledge retrieval into issue analysis.
- [ ] Add structured debugging and validated structured-output capability.
- [ ] Add transactional outbox for asynchronous indexing.
- [ ] Implement retry policy, idempotency, and reconciliation for downstream workflows.
- [ ] Add learning extraction from verified issue resolutions.
- [ ] Connect approved learning publication to indexing.
- [ ] Add end-to-end workflow tests covering recovery and partial failures.

**Exit:** The complete issue → resolution → proposal → approval → indexing → retrieval flow works, with durable recovery, authorization, idempotency, and audit evidence.

## Phase 7 — Frontend

- [ ] Set up the frontend application and shared API integration.
- [ ] Implement authentication and project selection.
- [ ] Implement issue intake and analysis status/result views.
- [ ] Implement candidate knowledge detail, provenance, and reuse feedback.
- [ ] Implement resolution and verification forms.
- [ ] Implement knowledge center and reviewer queue.
- [ ] Add frontend authorization, validation, and error-state coverage.

**Exit:** A team can complete the primary journey without API tooling.

## Phase 8 — Quality and demo

### Existing foundation

- [x] Establish backend unit and integration test suites.
- [x] Add Testcontainers-based integration tests for persistence-backed workflows.
- [x] Add issue-analysis worker lifecycle, lease, failure, and concurrency-related tests.

### Remaining acceptance evidence

- [ ] Build at least 60 synthetic benchmark cases.
- [ ] Compare keyword, vector, and hybrid retrieval.
- [ ] Measure Recall@5, precision@5, abstention, latency, and cost.
- [ ] Run security, reliability, and failure-injection tests.
- [ ] Verify backup, restore, replay, and recovery procedures.
- [ ] Prepare a repeatable three-developer demo.
- [ ] Document measured results, costs, limitations, and known failure modes.
- [ ] Record final acceptance results against the product requirements.

**Exit:** Acceptance criteria pass and demo evidence is reproducible.

## Implementation sequencing and dependencies

1. Keep Phase 0 design decisions visible while implementation continues. Do not silently treat unresolved design/implementation differences as approved.
2. Complete the remaining Phase 1–3 acceptance evidence before relying on those modules as stable foundations.
3. Implement Phase 4 knowledge lifecycle before allowing learnings into the retrieval index.
4. Implement Phase 5 retrieval with authorization and provenance before integrating it into the AI investigation workflow.
5. Extend Phase 6 incrementally, preserving the existing worker's lease, heartbeat, ownership, recovery, and bounded-concurrency guarantees.
6. Begin Phase 7 against stable API contracts; frontend work must not bypass backend authorization.
7. Complete Phase 8 acceptance evidence against the integrated end-to-end journey rather than treating passing backend tests as full product acceptance.

## Change control

For each material change, record rationale, affected documents/diagrams, data/API compatibility, security and operational impact, and approval.

Update this roadmap and the task tracker together whenever implementation status or a design decision changes. Mark a task complete only when its implementation evidence exists. Mark a phase complete only when its exit criteria have been demonstrated and recorded.
