# C4 Level 1 — System Context

```mermaid
flowchart LR
    Dev[Developer] -->|Submit issues, retrieve knowledge, record fixes| App[Never Solve It Twice]
    Reviewer[Knowledge Reviewer] -->|Review and approve learnings| App
    Admin[Organization / Project Admin] -->|Manage members and projects| App
    App <-->|Canonical data, audit, lexical and vector retrieval| DB[(PostgreSQL + pgvector)]
    App -->|Redacted prompts / embedding requests| AI[Gemini Cloud LLM / Ollama Local LLM / Configured Embedding Provider]
    AI -->|Structured output / vectors| App
    App -.->|Optional future integration| Tools[Issue tracker / Git provider]
    App -.->|Optional future memory adapter| External[Dedicated vector or memory service]
```

## Boundaries

The application owns application-managed authentication, identity, organization/project authorization, workflow state, knowledge approval, provenance, and retrieval filtering. Project-only visibility applies; organization roles do not grant implicit project data access. PostgreSQL is an infrastructure dependency controlled by the application. External AI providers receive only minimized, redacted context. Issue tracker and repository integrations are not required for MVP.

Meko is not a required external system. It may be evaluated as a future memory adapter if its capabilities, data handling, and access controls fit the product.
