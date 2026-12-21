# Deployment Design

**Status:** Revised v0.4.0 proposal

## 1. MVP topology

```mermaid
flowchart TB
  User[Browser] -->|HTTPS| Web[Next.js frontend]
  Web -->|HTTPS REST| App[Spring Boot application]
  App --> DB[(PostgreSQL 16/17 + pgvector >= 0.8.0)]
  App --> AI[Configured AI provider]
  Worker[Worker role / scheduled executor] --> DB
  Worker --> AI
```

For a demo, frontend and backend may be deployed together or separately. PostgreSQL should be a managed database where practical; a single EC2 host with Docker Compose is acceptable for a controlled demo, not a production availability claim.

## 2. Environments

- Local: Docker Compose, seeded synthetic data, provider mocks or developer API credentials.
- Test: isolated PostgreSQL instance with pgvector and deterministic fake AI adapters.
- Demo/staging: TLS, secrets outside repository, restricted network access, backups, monitoring, synthetic data only.

## 3. Configuration

Externalize database URL/credentials, JWT signing/rotation settings, password-hashing parameters, refresh-token policy, allowed origins, AI provider/model IDs, embedding model/dimensions, timeout/rate limits, and feature flags. Validate configuration at startup. Never bake secrets into images.

## 4. Database operations

Target PostgreSQL 16 or 17 with pgvector >= 0.8.0. Pin an exact image digest/tag after CI verifies extension availability, iterative HNSW scan settings, and Flyway migration behavior. Do not deploy a floating `latest` tag. Back up database and test restore. Include domain rows, outbox, and vector projection in backup/restore validation. Reindexing must be possible from canonical approved learning records.

## 5. Scaling path

First scale vertically and tune PostgreSQL/query/index configuration. Then separate worker deployment from API while retaining one codebase. Consider a dedicated vector store only when measured query volume, filtered-search latency, index maintenance, or operational constraints justify it. Microservices and orchestration platforms are not MVP prerequisites.

## 6. Production readiness gaps

Before production with real organizational data, complete threat review, retention/deletion, backup/restore, secret management, network policy, TLS, alerting, incident response, rate limits, and provider data-processing review.
