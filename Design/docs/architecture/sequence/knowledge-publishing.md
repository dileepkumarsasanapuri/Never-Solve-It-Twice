# Sequence — Learning Draft, Review, and Asynchronous Indexing

```mermaid
sequenceDiagram
  actor D as Developer
  actor R as Reviewer
  participant API as Spring Boot API
  participant DB as PostgreSQL
  participant O as Workflow Orchestrator
  participant LA as Learning Draft Capability
  participant Chat as Chat Model Provider
  participant W as Outbox / Index Worker
  participant E as Embedding Provider

  D->>API: POST learning-proposals from verified resolution
  API->>DB: Persist QUEUED execution + proposal request
  API-->>D: 202 Accepted + executionId
  O->>DB: Claim execution
  O->>LA: Redacted resolution context
  LA->>Chat: Bounded structured draft request
  alt Model succeeds and output validates
    Chat-->>LA: Draft content
    LA->>DB: Persist DRAFT, then PENDING_REVIEW; execution result includes proposalId
  else Model unavailable / invalid output
    LA->>DB: Persist execution failure + manual-draft-needed state
    D->>API: POST manual learning-proposals
    API->>DB: Persist DRAFT
  end
  R->>API: GET proposal detail
  R->>API: request-changes or approve
  API->>DB: Transaction: APPROVED + review record + outbox row
  API-->>R: 202 Accepted; indexing PENDING
  W-.->DB: Poll and claim outbox event with lease
  W->>E: Embed redacted approved revision
  E-->>W: Vector + model metadata
  W->>DB: Upsert projection + mark event processed
```

## Important ordering and semantics

- AI draft generation is asynchronous (`202`); manual draft creation is synchronous (`201`). No response claims a proposal exists before it is persisted.
- Approval and outbox insertion are atomic. Worker execution is asynchronous (dotted arrows) and idempotent by learning ID + revision + embedding model ID.
- Canonical approval precedes indexing. A failed embedding leaves the learning approved but not semantically retrievable until retry/reconciliation.
- Retrieval joins to canonical approved/non-revoked/non-superseded state and exact current revision. Stale vector rows never override canonical lifecycle state.
