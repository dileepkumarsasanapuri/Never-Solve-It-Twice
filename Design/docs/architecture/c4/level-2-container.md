# C4 Level 2 — Containers

```mermaid
flowchart TB
    Developer[Developer / API Client] -->|HTTPS REST| API[Spring Boot Modular Monolith]

    API --> DB[(PostgreSQL
    Domain tables + FTS + pgvector
    Issue analysis jobs + outbox)]

    API -.->|Claim durable jobs| Worker[Durable Job Workers
    Inside same deployment]
    Worker -->|Read and update job state| DB

    subgraph Backend["Spring Boot Backend Modules"]
        Auth[Identity & Access]
        Issues[Issues & Resolutions]
        Analysis[Issue Analysis API & Lifecycle]
        Investigation[Investigation Orchestrator]
        Retrieval[Knowledge Retrieval]
        Applicability[Deterministic Applicability Evaluator]
        Evidence[Investigation Evidence Factory]
        Knowledge[Knowledge & Review]
        Learning[Learning Lifecycle]
        Indexing[Knowledge Indexing Worker and Services]
        Audit[Audit & Observability]
    end

    API --- Auth
    API --- Issues
    API --- Analysis
    API --- Knowledge
    API --- Learning
    API --- Audit

    Worker -->|Claimed IssueAnalysis| Investigation
    Investigation -->|Authorized retrieval with persisted requester context| Retrieval
    Retrieval -->|Membership checks and knowledge queries| DB
    Retrieval -->|Approved knowledge candidates| Evidence
    Evidence -->|Deterministic applicability evaluation| Applicability
    Applicability -->|Bounded evidence records| Evidence
    Evidence -->|Investigation evidence| Investigation

    Investigation -->|Structured investigation request| ChatPort[ChatModelPort]
    ChatPort --> Sarvam[Sarvam AI - Implemented reasoning provider]

    Investigation -->|Persist versioned report| DB
    Investigation -->|Complete or fail analysis| Analysis

    Analysis -->|Issue analysis state| DB
    Issues -->|Resolution and verification| DB
    Knowledge -->|Approved knowledge records| DB
    Learning -->|Learning proposals and reviews| DB

    Learning -->|Approval event| Indexing
    Indexing -->|Claim, prepare and finalize indexing jobs| DB
    Indexing -->|Generate embeddings through EmbeddingPort| EmbeddingProvider[Configured Embedding Provider]
    Indexing -->|Persist vectors and indexing state| DB

    Investigation --> Audit
    Indexing --> Audit
    Analysis --> Audit
```

## Container notes

- The developer interacts with the backend through authenticated REST APIs. A separate presentation client may be added or connected, but the backend remains the authoritative application boundary.
- Spring Boot remains a modular monolith. The API and durable workers can run in the same deployment initially.
- PostgreSQL is the authoritative store for identity, organizations, projects, issues, resolutions, verification records, issue-analysis jobs, learning records, outbox events, full-text search data, and pgvector embeddings.
- Issue investigation reuses the existing durable `IssueAnalysis` lifecycle and worker. It does not introduce a second investigation job queue or duplicate job persistence.
- The investigation orchestrator composes existing capabilities: authorized knowledge retrieval, deterministic applicability evaluation, bounded evidence construction, model invocation, structured-output validation, and report persistence.
- The worker carries the persisted `IssueAnalysis.requestedBy` identity into retrieval. The retrieval service rechecks organization and project membership through the relevant membership repositories. Background execution must not bypass authorization.
- Hybrid retrieval uses PostgreSQL full-text search and pgvector. An organization- and project-scoped lexical fallback is implemented for cases where embeddings are disabled, incompletely configured, or the embedding adapter is unavailable. This investigation-specific behavior does not change the public semantic-search API contract.
- Investigation retrieval exposes two modes: `HYBRID` and `LEXICAL`. An empty evidence list represents a successful retrieval with no matches; it is not a separate retrieval mode. Authorization failures and retrieval errors are not treated as empty search results.
- The applicability evaluator is deterministic application logic. It evaluates candidate knowledge against the current issue's component and version information. Its outcomes are `SUPPORTING`, `RELATED`, `NOT_APPLICABLE`, and `UNKNOWN`. The language model does not decide whether historical knowledge is authoritative.
- `ChatModelPort` is the provider-neutral boundary for reasoning. Sarvam AI is an implemented and live-tested reasoning provider, accessed through a backend adapter. Provider-specific API details remain inside backend adapters.
- Embeddings remain independent of the reasoning provider. `EmbeddingPort` connects indexing and investigation retrieval to the configured embedding provider.
- The knowledge indexing worker coordinates outbox event processing, preparation, embedding generation, and finalization. Preparation validates the event and approved revision and builds the embedding document. The worker invokes `EmbeddingPort`; finalization validates the embedding and updates the vector projection, learning indexing state, and outbox event.
- The model produces an investigation report, not an authoritative resolution. It cannot mark an issue resolved or verified, approve or publish knowledge, modify source code, execute shell commands, deploy software, or access arbitrary URLs.
- Existing resolution, verification, learning proposal, review, approval, and indexing workflows remain responsible for authoritative knowledge creation and publication.
- Provider failures must not prevent developers from using manual issue, resolution, verification, and knowledge workflows.
- If worker load grows, split deployment roles before splitting domain services. API and worker processes can continue sharing the same codebase and database.