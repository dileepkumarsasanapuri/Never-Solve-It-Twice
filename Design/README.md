# Never Solve It Twice — Architecture & Design Blueprint

**Design baseline:** v0.4.1 proposal
**Design status:** Review clarifications applied; awaiting formal design sign-off
**Implementation status:** Backend baseline committed; additional backend changes under review; frontend not started
**Last updated:** 2026-12-21

## Product

An organization-aware engineering knowledge system that helps developers reuse **verified** solutions, investigate unfamiliar issues with bounded AI assistance, and convert verified fixes into reusable team knowledge.

## What we are building

For a team of three developers: Developer A investigates and verifies a fix; a reviewer approves a reusable learning; Developers B and C can later retrieve that learning within their authorized project scope, understand why it may apply, and inspect its source and verification evidence.

The system is not an autonomous coding agent, a generic chat wrapper, or a shared unfiltered transcript store. It is a governed knowledge lifecycle with AI-assisted retrieval and investigation.

## Read in this order

1. [Product requirements](docs/design/product-requirements.md)
2. [Scope and use cases](docs/design/scope-and-use-cases.md)
3. [Architecture overview](docs/architecture/architecture-overview.md)
4. [C4 diagrams](docs/architecture/c4/README.md)
5. [Agent workflows](docs/architecture/agent-workflows.md)
6. [Database design](docs/design/database-design.md)
7. [API specification](docs/design/api-specification.md)
8. [Security design](docs/design/security-design.md)
9. [Integration design](docs/design/integration-design.md)
10. [Frontend design](docs/design/frontend-design.md)
11. [Reliability](docs/operations/reliability.md)
12. [Issue analysis worker operations](docs/operations/issue-analysis-worker.md)
13. [Testing and benchmarks](docs/operations/testing-and-benchmarks.md)
14. [Deployment](docs/architecture/deployment/deployment-design.md)
15. [Sequences](docs/architecture/sequence/issue-analysis.md) and [publishing](docs/architecture/sequence/knowledge-publishing.md)
16. [Roadmap](docs/planning/implementation-roadmap.md), [tracker](docs/planning/task-tracker.md), and [review checklist](docs/planning/design-review-checklist.md)
17. [Architecture decisions](docs/architecture/decisions/README.md)
18. [v0.3.0 review response](docs/planning/review-response-v0.3.0.md), [v0.4.0 review response](docs/planning/review-response-v0.4.0.md), [v0.4.1 review response](docs/planning/review-response-v0.4.1.md), and [changelog](CHANGELOG.md)

## Architectural baseline

- Backend: Java 21 + Spring Boot 3.5.x, Maven, modular monolith.
- Frontend: Next.js App Router + TypeScript, using a same-origin Backend-for-Frontend (BFF), server-side token handling, and user-selectable light and dark themes. Frontend implementation has not started.
- System of record: PostgreSQL 17 with pgvector 0.8.x.
- Semantic retrieval: pgvector; hybrid retrieval combines vector similarity with relational filters and PostgreSQL full-text search.
- Schema migrations: Flyway.
- Chat/reasoning provider: Sarvam AI through the `ChatModelPort` abstraction, currently configured for `sarvam-105b`.
- Embedding provider: independent `EmbeddingPort` abstraction and separately configured embedding model. Chat and embedding provider selection are independent.
- Authentication: application-managed credentials, short-lived JWT access tokens, and rotating hashed refresh tokens.
- Authorization: explicit organization/project roles; project-only knowledge visibility; no implicit project access for `ORG_ADMIN`.
- Evidence and retention: structured text and external references; no binary evidence uploads in the MVP.
- Knowledge indexing: transactional outbox, asynchronous worker, embedding generation, and PostgreSQL/pgvector persistence.
- Local development: Docker Compose.
- Initial demo hosting: one application deployment plus managed or separately hosted PostgreSQL; AWS EC2 is an option, not a hard dependency.

PostgreSQL remains authoritative for approval, tenancy, knowledge lifecycle, and indexed knowledge state. A separate vector database or message broker is not required for the MVP.

## Implementation snapshot

The backend implementation has progressed beyond the original design-only planning stage.

The following implementation areas are implemented:

- Spring Boot application foundation and common API error handling.
- PostgreSQL persistence, Flyway migrations V1–V10, and pgvector integration.
- Identity, registration, authentication, JWT access tokens, refresh-token rotation and revocation, and login throttling.
- Organization and project entities, membership management, and project-scoped authorization.
- Issue creation, retrieval, and asynchronous issue-analysis lifecycle.
- Resolution records and verification evidence, including append-only verification-record enforcement.
- AI chat abstraction and Sarvam AI adapter using `sarvam-105b`.
- Separate embedding abstraction and embedding adapter.
- Knowledge proposal lifecycle, reviewer approval, rejection, and change requests.
- Transactional outbox and asynchronous knowledge indexing.
- Knowledge embeddings, PostgreSQL full-text search, and hybrid retrieval.
- Bounded AI-assisted investigation using retrieved knowledge and structured investigation reports.
- Worker leases, heartbeats, retries, recovery, bounded concurrency, and failure handling.

The backend has passed a full test run of 428 tests with zero failures and zero errors at the `22afdbd` implementation baseline.

The following work remains:

- Frontend application setup and implementation.
- End-to-end validation of the complete user journey through the frontend.
- Final benchmark, security, reliability, and demo acceptance evidence.
- Reconciliation of remaining design and API documentation with the implemented backend where necessary.

The implementation snapshot does not declare roadmap phases complete by itself. Phase completion requires recorded evidence in the task tracker.

## Non-negotiable invariants

1. An issue, an actual resolution, an AI suggestion, and a reusable learning are different records/concepts.
2. AI output is never automatically marked as a verified fix.
3. Only `APPROVED`, non-superseded, non-revoked learnings with a current indexed revision are eligible for normal retrieval. `ACTIVE` is not a lifecycle status.
4. Every search is scoped by authenticated organization and authorized project(s) before ranking results.
5. Similarity is a candidate-generation signal, not proof of applicability.
6. Retrieval failure is `MEMORY_UNAVAILABLE`, never an empty successful search.
7. Approval is committed before indexing; indexing is retryable and idempotent.
8. Every learning retains provenance to its source issue, verified resolution, reviewer, and version/environment context.
9. Secrets and sensitive values are redacted before external model calls; raw repository access is out of MVP.
10. A user can inspect, correct, reject, supersede, or revoke knowledge.

## Current gate

**Backend implementation baseline established. Frontend design documented; frontend implementation is the next major development phase.**

The backend implementation has been committed at `22afdbd`, with 428 tests passing at that baseline. The frontend design is documented in `docs/design/frontend-design.md` and awaits formal implementation-phase approval.

The current working tree also contains additional backend changes that have not yet been validated or committed. The committed test result must not be treated as validation of those changes.

Before the frontend implementation phase:

- Reconcile the API specification and remaining design documents with the implemented backend.
- Review and validate the current uncommitted backend changes separately.
- Establish the frontend application structure, BFF integration, authentication flow, and design tokens according to the frontend design.
- Record frontend implementation and acceptance evidence in the task tracker.

The task tracker and implementation roadmap remain the authoritative records of implementation progress and outstanding acceptance evidence.
