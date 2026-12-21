# C4 Level 3 — Backend Components

```mermaid
flowchart TB
    Controller[REST Controllers] --> AuthZ[Authorization Policy]
    Controller --> Identity[Identity and Membership Service]
    Controller --> Project[Project Service]
    Controller --> IssueSvc[Issue Application Service]
    Controller --> KnowledgeSvc[Knowledge Application Service]
    Controller --> ReviewSvc[Review Application Service]
    Controller --> Feedback[Learning Feedback Service]
    Controller --> AuditQuery[Audit Query Service]
    IssueSvc --> Orchestrator[Issue Workflow Orchestrator]
    Orchestrator --> Retrieval[Retrieval Capability]
    Orchestrator --> DebugAgent[Debugging Capability]
    KnowledgeSvc --> DraftWorkflow[Learning Draft Workflow]
    DraftWorkflow --> LearningAgent[Learning Draft Capability]
    Retrieval --> Search[Hybrid Search + Applicability]
    Search --> SearchRepo[Knowledge Search Repository]
    SearchRepo --> PG[(PostgreSQL + pgvector + FTS)]
    ReviewSvc --> PG
    PG -. polls/claims outbox .-> IndexWorker[Embedding / Index Worker]
    IndexWorker --> EmbedPort[Embedding Provider Port]
    EmbedPort --> EmbeddingAPI[Embedding API]
    IndexWorker --> PG
    DebugAgent --> LLMPort[Chat Model Port]
    LearningAgent --> LLMPort
    LLMPort --> ChatAPI[Chat Model API]
    Identity --> Audit[Audit Service]
    Project --> Audit
    IssueSvc --> Audit
    KnowledgeSvc --> Audit
    ReviewSvc --> Audit
    Feedback --> Audit
    Audit --> PG
    AuditQuery --> PG
    Feedback --> PG
```

## Responsibilities

- Controllers: transport validation and response codes only.
- Authorization Policy: derive allowed organization/project scopes from authenticated principal and enforce capabilities before every read/write/search.
- Identity and Project services: membership lifecycle, role changes, project creation, and audit emission.
- Application services: own transactions and domain invariants.
- Orchestrator: deterministic state transitions, timeouts, cancellation, retries, leases, and execution records.
- Retrieval: enforce filters in SQL, merge lexical/vector signals, perform deterministic applicability checks, and abstain when evidence is weak.
- Learning Draft Workflow: enqueue extraction as a durable execution and save a draft; manual draft entry remains available if the chat provider fails.
- Review: enforce verified-source and distinct-reviewer approval rules; write approval + outbox event atomically.
- Outbox/index worker: poll PostgreSQL asynchronously, generate embeddings, and upsert/deactivate index projections idempotently.
- Feedback: record one developer's reuse outcome per learning/issue and expose quality signals without treating feedback as proof.
- Audit: append immutable, redacted security/business events; query service enforces audit-read capability.
- Provider ports: isolate vendor SDKs and validate structured outputs.
