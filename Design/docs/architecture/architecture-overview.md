# Architecture Overview

**Status:** Revised v0.4.0 proposal

## 1. Architecture decision

Build a **modular monolith** with a synchronous REST API, durable asynchronous jobs, and a provider-neutral AI boundary. PostgreSQL is the authoritative store for domain state and the initial retrieval engine. `pgvector` stores embeddings alongside relational knowledge metadata; PostgreSQL full-text search supplies lexical matching.

Do not introduce a separate vector database for the first release. It would add another service, network boundary, backup/restore path, authorization integration, and operational failure mode before workload evidence exists.

## 2. Technology baseline

| Concern | Initial choice | Notes |
|---|---|---|
| Backend | Java 21, Spring Boot 3.x, Maven | Modular package-by-feature design |
| API | Spring MVC REST, JSON, OpenAPI | Version `/api/v1` |
| Persistence | PostgreSQL, Spring Data JPA/JDBC | Relational source of truth |
| Vector search | PostgreSQL 16/17 + pgvector >= 0.8.0 | Verify exact image and iterative HNSW scans in CI |
| Lexical search | PostgreSQL full-text search | Combine with vector and metadata filters |
| Migrations | Flyway | Extension and schema migrations tracked |
| Security | Spring Security, application-managed auth, JWT | Rotating opaque refresh tokens; Argon2id password hashes |
| AI | Gemini cloud API; Ollama local | Replaceable `ChatModelPort`; embedding provider selected separately |
| Frontend | Next.js, React, TypeScript | API-driven UI |
| Local runtime | Docker Compose | App, PostgreSQL, optional local model mock |
| Demo deployment | Single app deployment + PostgreSQL | EC2 is an option, not a requirement |

Exact dependency versions, image digest, embedding model/dimensions, and provider contracts remain validation tasks; the database target and chat-provider direction are selected.

## 3. High-level components

1. **Web client:** issue intake, result view, resolution form, knowledge center, review queue.
2. **API/security layer:** authentication, request validation, authorization, rate limiting, response mapping.
3. **Organization/project module:** memberships and access policy.
4. **Issue module:** issue lifecycle and issue context.
5. **Resolution module:** actual fix and verification evidence.
6. **Knowledge module:** learning proposal, approval, status, provenance, versioning.
7. **Retrieval module:** authorized hybrid search and applicability evaluation.
8. **AI module:** prompt construction, redaction, LLM/embedding ports, structured output validation.
9. **Workflow module:** execution state machine and durable job coordination.
10. **Indexing module:** outbox consumer, embedding generation, pgvector projection and retries.
11. **Audit/observability module:** immutable security and lifecycle events, metrics, correlation IDs.

## 4. Agent model: bounded capabilities, not autonomous actors

- Retrieval Agent: query normalization, candidate retrieval, applicability analysis.
- Debugging Agent: hypotheses and investigation plan; no direct system mutation.
- Learning Agent: drafts knowledge from a verified resolution; cannot approve it.
- Workflow Orchestrator: deterministic state machine that invokes these capabilities and persists progress.

These can be ordinary Spring services with clear interfaces. Do not create separate agent processes or let an LLM choose arbitrary tools in MVP.

## 5. Knowledge lifecycle and indexing

PostgreSQL owns the canonical learning and approval state. On approval, one database transaction updates the learning state and inserts an outbox event. A worker claims the event, creates an embedding through the configured embedding provider, and upserts the searchable projection into a pgvector-backed table. The relational learning remains authoritative. Retrieval joins/filter-checks approved, non-superseded, non-revoked learnings; an index row alone never grants visibility.

## 6. Retrieval pipeline

1. Authenticate caller and resolve organization/project permissions.
2. Validate project selection and issue context.
3. Redact sensitive content before model/embedding calls.
4. Build search query and metadata constraints.
5. Run lexical + vector candidate search with tenant/project predicates in SQL.
6. Merge/rerank a bounded candidate set.
7. Evaluate applicability using component, error signature, root cause, version, environment, preconditions, and known limitations.
8. Return top candidates with source, verification, confidence band, differences, and abstention reasons.

## 7. Provider boundary

Define application-owned interfaces for embeddings and optional LLM chat. Keep the initial retrieval index in PostgreSQL. If scale or workload later justifies Qdrant/Meko/another store, add an adapter and migration/reconciliation plan. The abstraction does not make migration free: embeddings, filters, consistency, deletion, and authorization behavior must be revalidated.

## 8. Key trade-offs

- pgvector simplifies MVP operations and keeps metadata filtering close to canonical data.
- A dedicated vector engine may offer specialized indexing or scale characteristics later, but adds operational and consistency costs now.
- Hybrid search improves recall for exact error strings while vector search helps paraphrases.
- Human approval and verification add friction but prevent untrusted AI output from polluting shared memory.
- Async indexing means newly approved knowledge may have a short indexing delay; API must expose `PENDING`/`PROCESSING` until searchable.


## Locked integration and access decisions

Application-managed authentication; explicit organization/project roles with an independent project `can_review` capability; project-only knowledge visibility; Gemini cloud inference and Ollama local development behind replaceable provider ports. PostgreSQL 16/17 + pgvector >= 0.8.0 is the target. Verification evidence is text/reference metadata only; retention defaults and user PII tombstoning are specified in database-design.md and security-design.md.
