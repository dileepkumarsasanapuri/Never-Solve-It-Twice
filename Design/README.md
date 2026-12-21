# Never Solve It Twice — Architecture & Design Blueprint

**Design baseline:** v0.4.1 proposal
**Design status:** Review clarifications applied; awaiting formal design sign-off
**Implementation status:** Backend implementation in progress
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
10. [Reliability](docs/operations/reliability.md)
11. [Issue analysis worker operations](docs/operations/issue-analysis-worker.md)
12. [Testing and benchmarks](docs/operations/testing-and-benchmarks.md)
13. [Deployment](docs/architecture/deployment/deployment-design.md)
14. [Sequences](docs/architecture/sequence/issue-analysis.md) and [publishing](docs/architecture/sequence/knowledge-publishing.md)
15. [Roadmap](docs/planning/implementation-roadmap.md), [tracker](docs/planning/task-tracker.md), and [review checklist](docs/planning/design-review-checklist.md)
16. [Architecture decisions](docs/architecture/decisions/README.md)
17. [v0.3.0 review response](docs/planning/review-response-v0.3.0.md), [v0.4.0 review response](docs/planning/review-response-v0.4.0.md), [v0.4.1 review response](docs/planning/review-response-v0.4.1.md), and [changelog](CHANGELOG.md)

## Architectural baseline

- Backend: Java 21 + Spring Boot 3.x, Maven, modular monolith.
- Frontend: Next.js + TypeScript.
- System of record: PostgreSQL 16/17 with pgvector >= 0.8.0.
- Semantic retrieval: `pgvector`; hybrid retrieval combines vector similarity with relational filters and PostgreSQL full-text search.
- Schema migrations: Flyway.
- Designed AI integration: Gemini cloud inference and Ollama local development behind replaceable chat/embedding ports; exact model IDs and embedding model remain validation items.
- Current backend AI implementation: an OpenAI-compatible chat adapter, currently configured with Groq-compatible defaults. This is an implementation choice that must be reconciled with the designed Gemini/Ollama provider strategy before the integration baseline is considered finalized.
- Authentication: application-managed credentials, short-lived JWTs, rotating hashed refresh tokens.
- Authorization: explicit organization/project roles; project-only knowledge visibility; no implicit project access for `ORG_ADMIN`.
- Evidence and retention: structured text + external references only; 30-day refresh-token cleanup, 90-day redacted execution retention, 24-hour revoked-embedding cleanup, and user PII tombstoning.
- Local development: Docker Compose.
- Initial demo hosting: one application deployment plus managed or separately hosted PostgreSQL; AWS EC2 is an option, not a hard dependency.

Meko, Qdrant, Weaviate, Pinecone, Redis, or another vector service may be evaluated later. None is required for the MVP. The `KnowledgeSearchPort` and `KnowledgeIndexPort` boundaries isolate retrieval/index mechanics, but PostgreSQL remains authoritative for approval, tenancy, and knowledge lifecycle state.

## Implementation snapshot

The backend implementation has progressed beyond the original design-only planning stage.

The following implementation areas currently exist:

- Spring Boot application foundation and common API error handling.
- PostgreSQL persistence and Flyway migrations V1–V7.
- Identity, authentication, JWT access tokens, refresh-token rotation and revocation, and login throttling.
- Organization and project entities, membership management, and authorization.
- Issue creation and retrieval.
- Resolution records and verification evidence, including append-only verification-record enforcement.
- AI chat model abstraction and OpenAI-compatible adapter.
- Asynchronous issue-analysis lifecycle and API.
- Background issue-analysis worker with database-backed claiming, leases, heartbeats, recovery, bounded concurrency, failure handling, and operational documentation.

The knowledge lifecycle, embedding/indexing pipeline, hybrid retrieval, complete issue-to-knowledge workflow, frontend, and final benchmark/demo acceptance remain outstanding.

The implementation snapshot is not a declaration that the corresponding roadmap phases have passed their exit criteria. Phase completion requires recorded evidence in the task tracker.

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

**Design sign-off remains open (Phase 0). Backend implementation is in progress.**

The v0.4.1 design baseline contains review clarifications but has not yet received formal sign-off. Implementation work has proceeded on the backend foundation, identity/access, issue/resolution, and issue-analysis execution capabilities.

Do not treat implementation as proof that every design decision or external integration has been validated. In particular, reconcile the current Groq-compatible chat configuration with the Gemini/Ollama design decision, validate the PostgreSQL/pgvector deployment target, and complete the remaining security, privacy, API-contract, and operational reviews.

The task tracker and implementation roadmap are the authoritative records of implementation progress and outstanding acceptance evidence.
