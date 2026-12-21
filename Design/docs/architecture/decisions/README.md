# Architecture Decision Records

**Status:** Architecture baseline proposed for Phase 0 sign-off; user-selected decisions are recorded below.

## ADR-001 — Modular monolith for MVP

**Decision:** One Spring Boot codebase organized by domain modules.
**Reason:** Fast delivery, simple deployment, clear boundaries without distributed-system overhead.
**Revisit when:** independent scaling/release needs are demonstrated.

## ADR-002 — PostgreSQL is the source of truth

**Decision:** Canonical issues, resolutions, learnings, approvals, permissions, audit, and job state live in PostgreSQL.
**Reason:** relational integrity, transactions, and consistent authorization.

## ADR-003 — pgvector as initial retrieval index

**Decision:** Use PostgreSQL full-text search plus pgvector for MVP hybrid retrieval. Meko and dedicated vector stores are optional future adapters.
**Reason:** avoids an additional stateful service and keeps metadata filters and lifecycle state close to the index.
**Trade-off:** specialized vector systems may outperform PostgreSQL for some scale/filter patterns; benchmark before migration.

## ADR-004 — Human approval before shared publication

**Decision:** A verified resolution creates a proposal; a reviewer must approve it before normal retrieval.
**Reason:** prevent speculative or incorrect AI output from contaminating team knowledge.

## ADR-005 — Durable outbox for indexing

**Decision:** Approval and outbox event commit atomically; asynchronous worker creates embeddings and updates the searchable projection.
**Reason:** avoid dual-write loss and support retry/reconciliation.

## ADR-006 — Bounded AI capabilities, deterministic orchestration

**Decision:** Retrieval, debugging, and learning extraction are application-controlled services with structured model calls. No autonomous arbitrary tool use in MVP.
**Reason:** predictable behavior, security, and testability.

## Superseded assumptions

The previous draft treated Meko as the initial external memory provider and described external-memory publication. This is superseded by ADR-003 and ADR-005. The current design indexes approved learnings in PostgreSQL/pgvector first.


## ADR-007 — Application-managed authentication

**Decision:** The MVP owns registration/login, short-lived access JWTs, opaque refresh tokens hashed at rest, rotation, reuse detection, and family revocation. Password hashes use Argon2id (BCrypt fallback only if required).
**Reason:** Keeps the demo self-contained and gives the application explicit control over membership and session lifecycle.
**Trade-off:** The team owns credential security, abuse protection, recovery, and operational responsibility; this must receive security review before production.

## ADR-008 — Explicit organization and project authorization

**Decision:** Organization roles are `ORG_OWNER`, `ORG_ADMIN`, and `ORG_MEMBER`. Project membership has one base role (`PROJECT_MAINTAINER`, `PROJECT_CONTRIBUTOR`, `PROJECT_VIEWER`) plus an independent `can_review` capability. `ORG_ADMIN` has no implicit private project access. Knowledge visibility is project-only.
**Reason:** Least privilege and simple, auditable access boundaries.

## ADR-009 — Gemini cloud and Ollama local model providers

**Decision:** Use Google Gemini API for cloud LLM inference and Ollama for local development behind `ChatModelPort`; keep embedding provider separate and replaceable behind `EmbeddingPort`.
**Reason:** A practical cloud/local development split without coupling domain logic to a vendor.
**Open validation:** Exact chat model IDs, embedding model/dimensions, structured-output support, latency, cost, and data handling.

## ADR-010 — PostgreSQL and pgvector compatibility target

**Decision:** Target PostgreSQL 16 or 17 with pgvector >= 0.8.0, plus PostgreSQL full-text search. Pin the exact image only after CI verifies the extension, Flyway migrations, and filtered HNSW iterative scans.
**Reason:** Keep relational authorization and hybrid retrieval close while addressing filtered ANN recall behavior.

## ADR-011 — Project-only knowledge and minimal evidence retention

**Decision:** MVP knowledge is project-only. Verification evidence is structured text and external references, with no binary uploads. Apply 30-day refresh-token cleanup, 90-day redacted execution retention, 24-hour asynchronous physical deletion of revoked embeddings, and user PII tombstoning while retaining institutional knowledge/audit subject to law and policy.
**Reason:** Minimize data exposure and avoid losing approved institutional knowledge when contributors leave.
