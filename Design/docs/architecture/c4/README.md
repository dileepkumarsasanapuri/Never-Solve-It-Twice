# C4 Architecture Views

**Document status:** Implementation-aligned

**Architecture baseline:** v0.6.0

These diagrams describe the current implementation-aligned architecture of Never Solve It Twice, a developer support memory system.

The architecture retains the PostgreSQL 17 + pgvector >= 0.8.0 baseline, with PostgreSQL as the authoritative data store for domain records, full-text search, vector embeddings, and durable job state.

The diagrams distinguish implemented application capabilities from future extensions. They describe the current modular monolith, its external provider boundaries, and the responsibilities of its backend components.

- [Level 1 — System context](level-1-system-context.md)
- [Level 2 — Containers](level-2-container.md)
- [Level 3 — Backend components](level-3-component.md)
- [Level 4 — Code/interface boundaries](level-4-code.md)

## Diagram conventions

- Solid arrows represent synchronous interactions, dependencies, or database operations.
- Dotted arrows represent asynchronous jobs, events, or background processing.
- PostgreSQL is the source of truth and initial semantic/lexical retrieval store.
- Chat-model and embedding providers are external dependencies accessed through backend provider adapters.
- Sarvam AI is an implemented reasoning provider behind `ChatModelPort`.
- Embedding generation remains independent behind `EmbeddingPort`.
- Components explicitly identified as future work represent proposed extensions and must not be interpreted as already implemented.
- Provider failures must be handled explicitly without preventing manual application workflows.
- AI-generated investigation reports are advisory; existing resolution, verification, review, and approval workflows remain authoritative.
