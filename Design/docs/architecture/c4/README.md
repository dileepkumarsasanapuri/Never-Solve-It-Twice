# C4 Architecture Views

All diagrams describe the v0.4.0 PostgreSQL 16/17 + pgvector >= 0.8.0 baseline. They are conceptual; provider-specific deployment details are intentionally left configurable.

- [Level 1 — System context](level-1-system-context.md)
- [Level 2 — Containers](level-2-container.md)
- [Level 3 — Backend components](level-3-component.md)
- [Level 4 — Code/interface boundaries](level-4-code.md)

## Diagram conventions

- Solid arrows represent synchronous request/response or database transactions.
- Dotted arrows represent asynchronous jobs/events.
- PostgreSQL is the source of truth and initial semantic/lexical retrieval store.
- LLM and embedding providers are external dependencies; the system must handle their failure explicitly.
