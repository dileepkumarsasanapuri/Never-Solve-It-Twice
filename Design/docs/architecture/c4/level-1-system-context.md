# C4 Level 1 — System Context

```mermaid
flowchart LR
    Dev[Developer] -->|Submit issues, investigate problems, retrieve knowledge, record fixes| App[Never Solve It Twice]

    Reviewer[Knowledge Reviewer] -->|Review and approve learning proposals| App

    Admin[Organization / Project Admin] -->|Manage organizations, projects and memberships| App

    App <-->|Domain records, workflow state, audit, lexical and vector retrieval| DB[(PostgreSQL + pgvector)]

    App -->|Bounded investigation requests| Sarvam[Sarvam AI - Implemented Reasoning Provider]
    Sarvam -->|Structured reasoning output| App

    App -->|Embedding requests| Embed[Configured Embedding Provider]
    Embed -->|Embedding vectors| App

    App -.->|Optional future integration| Tools[Issue Tracker / Git Provider]
```

## System responsibilities

Never Solve It Twice is a developer support memory system that helps engineering teams capture verified solutions, investigate recurring issues, and reuse relevant engineering knowledge.

The application owns:

- Authentication and identity.
- Organization and project membership authorization.
- Issue, resolution and verification workflows.
- Durable issue-analysis execution.
- Knowledge proposal, review and approval workflows.
- Knowledge provenance and retrieval filtering.
- Audit and workflow state.

PostgreSQL is the authoritative data store. It stores domain records, durable job state, full-text search data and vector embeddings.

## External system boundaries

- **Sarvam AI:** Implemented reasoning provider, accessed through the backend's `ChatModelPort` boundary. The Sarvam adapter has been implemented and live-tested using the `sarvam-105b` model.
- **Embedding provider:** A separately configured provider accessed through the existing `EmbeddingPort`. It is independent of the reasoning provider.
- **Issue tracker / Git provider:** Optional future integrations. They are not required for the current MVP.

AI requests contain the issue context and bounded historical evidence required for investigation. Provider-specific implementation details remain inside backend adapters. Broader sensitive-data redaction controls remain an area for further engineering work.

## Authority and trust boundaries

The application, not the language model, controls authorization, workflow transitions, verification, review and knowledge publication.

AI-generated investigation reports are advisory. They cannot establish that a fix is correct, mark an issue resolved or verified, approve knowledge, modify source code, execute shell commands, deploy software, or access arbitrary URLs.

Human review and existing resolution and verification workflows remain authoritative.

Meko is not a required external system. A dedicated external memory service may be evaluated in the future only if its capabilities, data handling and access controls justify the additional dependency.