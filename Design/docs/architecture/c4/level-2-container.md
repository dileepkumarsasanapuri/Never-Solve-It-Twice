# C4 Level 2 — Containers

```mermaid
flowchart TB
    Browser[Browser / Next.js UI] -->|HTTPS REST| API[Spring Boot Modular Monolith]
    API --> DB[(PostgreSQL
Domain tables + FTS + pgvector)]
    API -.-> Worker[Durable Job Worker
inside same deployment initially]
    Worker --> DB
    API --> AI[Gemini Cloud / Ollama Local / Embedding Provider]
    Worker --> AI
    subgraph Backend modules
      Auth[Identity & Access]
      Issues[Issues & Resolutions]
      Knowledge[Knowledge & Review]
      Retrieval[Hybrid Retrieval]
      Orchestration[Workflow Orchestration]
      Index[Indexing & Outbox]
      Audit[Audit & Observability]
    end
    API --- Auth
    API --- Issues
    API --- Knowledge
    API --- Retrieval
    API --- Orchestration
    Worker --- Index
    API --- Audit
```

## Container notes

- Next.js is a presentation client; it does not call model or vector providers directly.
- Spring Boot is deployed as one application initially. Worker scheduling can run in the same process for MVP, with database-backed job claiming to avoid duplicate work.
- PostgreSQL contains relational domain data, FTS vectors, pgvector embeddings, outbox rows, and job state.
- Gemini is used for cloud LLM inference and Ollama for local development; embedding provider is selected independently. All providers are accessed through backend adapters only.
- Authentication is application-managed; project visibility is enforced by the backend and SQL query scope.
- If worker load grows, split deployment roles before splitting domain services; both can continue sharing the same codebase and database.
