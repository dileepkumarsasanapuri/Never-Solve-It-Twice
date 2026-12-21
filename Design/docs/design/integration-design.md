# Integration Design

**Status:** Revised v0.4.0 decision

## 1. Initial integration set

Required:
- PostgreSQL with pgvector extension.
- Google Gemini API is the cloud chat/LLM provider for MVP.
- Ollama is the local-development chat/LLM provider.
- Embedding provider/model is a separate explicit selection; it must be compatible with pgvector dimensions and validated in retrieval benchmarks. Do not assume the chat model supplies the embedding model.

Optional future:
- Meko or another memory provider.
- Qdrant, Weaviate, Pinecone, Redis, or another vector database.
- Git provider, issue tracker, CI system, Slack/Teams.

## 2. Provider ports

- `EmbeddingPort`: text → vector + model identifier + usage metadata.
- `ChatModelPort`: structured request → validated structured result.
- `KnowledgeSearchPort`: authorized request → candidates/provenance.
- `KnowledgeIndexPort`: upsert/deactivate a learning revision.

PostgreSQL adapter implements search and index ports. Embedding/chat adapters encapsulate provider SDKs. Business services must not import vendor SDK types.

## 3. Provider environments and governance

- `SPRING_AI_CHAT_PROVIDER=gemini` for cloud/demo; `ollama` for local development. Exact supported model IDs are pinned in environment configuration and recorded in `agent_executions` metadata.
- No provider-specific type may cross `ChatModelPort` or `EmbeddingPort` boundaries. Timeouts, token/output limits, structured-output validation, bounded retries, and cost/usage telemetry are mandatory.
- Provider selection is configuration, not a domain-level branch. Gemini outage must not prevent manual issue/resolution/proposal workflows; Ollama is a local development option, not an automatic production failover.

## 4. Embedding model governance

Record provider, model ID, dimensions, normalization strategy, and content hash for each embedding. A model/dimension change requires a versioned re-embedding migration; never compare vectors from incompatible models/dimensions. Support dual-index/rebuild only when an upgrade is deliberately scheduled.

## 5. External provider safety

- Redact/minimize content before transmission.
- Configure connection/read timeouts and bounded retries.
- Retry only transient failures; do not retry validation/authentication errors indefinitely.
- Track provider usage/cost and rate limits.
- Do not send tenant-wide datasets for a single issue query.

## 6. Meko and dedicated vector stores

Meko is optional. Before adding it, inspect the actual tool/API schema, tenancy model, retention/deletion behavior, metadata filters, idempotency support, data residency, and failure semantics. A provider comparison must benchmark filtered retrieval and operational burden against pgvector. Do not assume an adapter makes all providers behaviorally interchangeable.

## 7. Future source integrations

Use explicit OAuth scopes and per-organization installation credentials. Import only selected repositories/projects. Preserve source IDs and URLs as provenance. Apply the same tenant/project policy to imported content. Avoid indexing secrets, private customer data, or entire repositories by default.
