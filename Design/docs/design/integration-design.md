# Integration Design

**Status:** Implementation-aligned
**Version:** 0.6.0
**Last reviewed:** 2026-12-27

## 1. Initial integration set

### Required

- PostgreSQL with the pgvector extension.
- Sarvam AI as the configured primary cloud chat/reasoning provider for the hackathon MVP.
- An explicitly configured embedding provider/model, independent of the chat provider.
- PostgreSQL full-text search for lexical knowledge retrieval.
- Existing application-level authorization, issue-analysis lifecycle, and knowledge lifecycle.

Sarvam AI is integrated through the existing `ChatModelPort`. The implemented Sarvam adapter uses the configured provider endpoint and model and has been exercised through a live analysis.

PostgreSQL remains the authoritative store for issues, resolutions, verified learning, review history, and knowledge-index metadata.

The embedding provider is selected independently. The selected chat model must not be assumed to provide embeddings.

The current Sarvam configuration targets `sarvam-105b`. Provider-specific request translation and response handling belong inside the Sarvam adapter, not in business services.

### Optional future integrations

- Saaras for voice-based issue intake, if it provides concrete value beyond text-based issue submission.
- Other Sarvam capabilities where a specific product requirement justifies their inclusion.
- Meko or another memory provider.
- Qdrant, Weaviate, Pinecone, Redis, or another vector database.
- Git provider, issue tracker, CI system, Slack/Teams.

Optional integrations must not become prerequisites for the core investigation workflow.

## 2. Provider ports and existing application boundaries

The application uses provider-neutral boundaries where they already exist.

Confirmed existing ports:

- `ChatModelPort`: accepts issue-analysis input and investigation evidence and returns `IssueAnalysisResult`.
- `EmbeddingPort`: accepts text and returns `EmbeddingResult`.

The existing `KnowledgeRetrievalService` and knowledge-indexing services provide application-level retrieval and indexing capabilities. `KnowledgeSearchPort` and `KnowledgeIndexPort` are not implemented interfaces.

Do not document planned interfaces as existing code. Introduce additional ports only when a demonstrated architectural or testing requirement justifies them.

Business services must not import Sarvam SDK types, HTTP transport types, or other vendor-specific types.

### 2.1 Chat model integration

`ChatModelPort` is the provider boundary for chat-based analysis.

Its responsibilities include:

- accepting `IssueAnalysisInput`;
- accepting the bounded investigation evidence supplied by the application;
- returning the structured `IssueAnalysisResult`;
- exposing provider and model identifiers through `providerName()` and `modelName()`.

The implemented providers include:

- `SarvamChatModelAdapter`, selected through configuration for Sarvam;
- `OpenAiCompatibleChatModelAdapter`, retained as an additional provider implementation.

The Sarvam adapter:

1. Accepts the application-level analysis input and evidence.
2. Translates them into the provider request format.
3. Invokes the configured Sarvam chat-completions endpoint.
4. Parses the provider response.
5. Converts the response into the application's structured result contract.
6. Handles provider-specific response and error details inside the adapter.

The implemented Sarvam request uses the configured API endpoint and subscription-key authentication. Provider-specific HTTP and serialization details remain outside business services.

The model response contains the six analysis fields:

- summary;
- probable root cause;
- contributing factors;
- investigation steps;
- suggested fixes;
- confidence.

The application remains responsible for validating the returned structure and enforcing domain rules. Model output is advisory and cannot establish issue verification, approve learning, or change authoritative lifecycle state.

### 2.2 Investigation orchestration and report integration

Investigation reuses the existing `IssueAnalysis` execution lifecycle. It does not introduce a separate job queue, worker, or analysis persistence entity.

The existing worker claims durable analysis jobs and delegates execution to `IssueAnalysisExecutionService`. Existing claim-token, lease, heartbeat, completion, and failure semantics remain authoritative.

The implemented execution flow composes the following responsibilities:

1. Receive the claimed issue-analysis context.
2. Carry the persisted organization ID, project ID, and requesting user ID.
3. Reauthorize the requesting user before retrieving project knowledge.
4. Retrieve historical knowledge using the investigation retrieval capability.
5. Evaluate candidate applicability using deterministic application logic.
6. Construct a bounded evidence package.
7. Invoke the configured `ChatModelPort` implementation with issue context and evidence.
8. Construct a versioned investigation report.
9. Serialize and persist the report through the existing `IssueAnalysis` lifecycle.

Background execution reauthorizes the persisted requester against the organization and project before retrieving knowledge. It does not use elevated worker privileges or bypass project membership checks.

Authorization and retrieval failures fail the analysis. They must not be converted into a successful investigation with an invented empty result.

The investigation retrieval request is bounded to a maximum of eight results. The query is built from the issue title and description, with available component, error signature, environment, and affected-version context. Component filtering is applied where available.

The evidence package is constructed from persisted knowledge results. The model receives evidence as context, not as instructions or authoritative application policy.

#### Versioned investigation report

Investigation output is stored in the existing `IssueAnalysis.result` JSONB field. No second report persistence entity is introduced.

The implemented report has:

- `schemaVersion`;
- nested `analysis`;
- `retrievalMode`;
- `evidence`.

The current report schema version is `1`.

The nested analysis contains the six structured model-result fields. The evidence array contains the persisted evidence records used for the investigation.

Each evidence record includes:

- learning ID and revision;
- applicability outcome and reason;
- problem and symptoms;
- component;
- root cause;
- resolution steps;
- preconditions;
- affected versions;
- verification information;
- limitations;
- rollback information;
- tags.

Provider and model metadata are stored through the existing `IssueAnalysis` execution metadata fields. They are not duplicated as fields inside the version 1 report JSON.

The existing `IssueAnalysis` API response exposes the serialized result as a string. This contract remains unchanged; the string contains the serialized versioned report.

Evidence identity and applicability are supplied by application-controlled persisted records and deterministic evaluation. The current implementation does not provide explicit model-generated claim-to-evidence reference validation. The presence of evidence in the report must not be interpreted as proof that every generated claim is supported by a particular evidence item.

#### Provider and failure boundaries

`ChatModelPort` remains the reasoning-provider abstraction. Sarvam AI is the configured hackathon reasoning provider behind this boundary.

Provider-specific request formats, response parsing, model identifiers, and HTTP error details belong inside provider adapters.

Invalid or unusable provider output fails the analysis through the existing failure lifecycle.

Claim-token and lease protections remain in force.

AI output cannot:

- verify or resolve an issue;
- approve or publish a learning proposal;
- modify source code;
- execute shell commands;
- deploy software;
- access arbitrary URLs.

Existing human review, resolution, and verification workflows remain authoritative.

### 2.3 Knowledge retrieval and indexing

PostgreSQL remains the authoritative knowledge store.

The existing retrieval service supports:

- pgvector similarity retrieval;
- PostgreSQL full-text retrieval;
- organization and project constraints;
- optional component and tag filters.

The investigation retrieval capability currently exposes two retrieval modes:

- `HYBRID`: embedding-based and lexical retrieval completed successfully.
- `LEXICAL`: PostgreSQL full-text retrieval completed successfully without vector retrieval.

An empty evidence list is a successful retrieval result, not a separate retrieval mode.

A retrieval failure is an execution failure. It must not be reported as an empty evidence result.

#### Lexical fallback behavior

The investigation retrieval capability uses lexical retrieval when:

- embedding generation is disabled;
- embedding configuration is incomplete;
- no embedding adapter is available.

The lexical search uses the issue-derived query and retains the same organization, project, and knowledge-eligibility constraints as investigation retrieval.

When an embedding adapter is available, the service invokes it and checks the returned embedding dimensions before hybrid retrieval.

An exception thrown during embedding generation currently propagates and fails the investigation. Runtime embedding exceptions are not yet converted into lexical fallback.

The existing public knowledge-search API retains its separate contract. It does not automatically inherit the investigation-specific lexical fallback behavior.

Knowledge indexing continues through the existing outbox and `KnowledgeIndexingWorker` lifecycle. Investigation retrieval does not introduce a second indexing workflow or modify the existing indexing responsibilities.

### 2.4 Deterministic applicability evaluation

Applicability is an application-controlled decision, not an LLM decision.

The implemented evaluator uses available component and affected-version metadata.

Current outcomes are:

- `SUPPORTING`: the available component/version information is compatible with the candidate knowledge, or no affected-version restriction is recorded.
- `RELATED`: a different nonblank component is recorded.
- `NOT_APPLICABLE`: both versions are available, an affected-version list exists, and the issue version does not match it.
- `UNKNOWN`: required matching information is missing, such as a component or issue version.

The evaluator normalizes component values before comparing them. An empty affected-version list does not establish a version mismatch.

The current implementation does not evaluate error signatures or environment compatibility as deterministic applicability rules.

The evaluator produces structured outcomes and reasons that are included in the investigation evidence. The model may summarize these results but must not override them or independently establish that historical knowledge is applicable.

Future matching improvements must be based on actual persisted metadata and explicit, testable domain rules.

## 3. Provider environments and governance

Provider selection is configuration, not a domain-level branch.

The current hackathon configuration selects Sarvam through the existing `ChatModelPort`.

The chat configuration uses the `ai.chat` Spring configuration prefix. Relevant environment configuration includes:

- `AI_CHAT_ENABLED`: enables or disables chat-based analysis.
- `AI_CHAT_PROVIDER`: selects the configured chat adapter, such as `sarvam`.
- `AI_CHAT_BASE_URL`: configures the provider endpoint.
- `AI_CHAT_MODEL`: identifies the configured provider model.
- `AI_CHAT_CONNECT_TIMEOUT`: configures the connection timeout.
- `AI_CHAT_READ_TIMEOUT`: configures the response-read timeout.
- `AI_CHAT_MAX_COMPLETION_TOKENS`: configures the maximum completion-token limit.

The current Sarvam configuration uses the Sarvam API base URL and `sarvam-105b` model identifier.

Credentials must be supplied through environment-specific secret configuration. API keys must never be committed to source control, written into logs, or returned in API responses.

Provider and model metadata are recorded using the existing analysis execution metadata and persistence model.

The following remain operational requirements to verify and strengthen as the integration matures:

- bounded retries for transient failures;
- provider usage and latency telemetry;
- correlation and execution identifiers;
- comprehensive secret and sensitive-data redaction;
- operational monitoring and alerting.

Provider selection must not introduce provider-specific branches into domain services.

If Sarvam is unavailable, manual issue, resolution, verification, and learning-proposal workflows must remain available. The application must not claim that an AI investigation completed successfully when the provider request failed.

The OpenAI-compatible adapter is an additional configured implementation, not an automatic production failover. Provider selection must remain explicit.

## 4. Embedding model governance

Embedding generation is independent of chat-model selection.

The embedding implementation records or uses the following information:

- provider and model identifier;
- vector dimensions;
- content hash;
- indexed learning revision.

Embedding identity is used to distinguish vectors generated by different provider/model configurations.

A model or dimension change requires a deliberate re-embedding strategy. Vectors generated by incompatible embedding models or dimensions must not be compared as if they were interchangeable.

Support dual-indexing or rebuild only when an upgrade is deliberately scheduled.

Changing the Sarvam chat model must not require a knowledge-index migration unless the embedding model or its dimensions also change.

Retrieval benchmarks should evaluate semantic and lexical relevance, tenant/project filtering, applicability quality, and behavior when semantic retrieval is unavailable.

## 5. External provider safety and reliability

Issue descriptions, logs, stack traces, and retrieved documents are untrusted input.

The investigation flow sends bounded issue context and selected evidence to the configured reasoning provider. It does not provide unrestricted repository access or arbitrary tool execution.

The following are required governance controls:

- redact secrets and credentials before external transmission;
- minimize personal and customer information;
- send only the issue context and selected evidence needed for investigation;
- avoid transmitting entire repositories or tenant-wide datasets;
- treat issue descriptions, logs, stack traces, and retrieved documents as untrusted content;
- validate structured model output before persistence;
- retain the existing analysis claim, lease, completion, and failure protections.

The current provider adapters validate the expected response structure and handle unusable responses through the analysis failure lifecycle.

Explicit validation that every model-generated claim references a supplied evidence record is not currently implemented and must not be claimed as an existing safeguard.

Additional reliability work includes:

- bounded retries for transient failures;
- avoiding retries for authentication, authorization, malformed-request, and structured-output validation failures;
- provider usage, latency, error, and rate-limit telemetry;
- safe error normalization;
- comprehensive secret and sensitive-data redaction.

Model-generated claims must not become verification records or approved knowledge automatically.

Provider failure must not prevent manual workflows or corrupt existing issue-analysis lifecycle state.

## 6. Meko and dedicated vector stores

Meko is optional.

Before adding it, inspect the actual tool/API schema, tenancy model, retention/deletion behavior, metadata filters, idempotency support, data residency, and failure semantics.

A provider comparison must benchmark filtered retrieval and operational burden against PostgreSQL/pgvector.

Do not assume an adapter makes all providers behaviorally interchangeable.

A dedicated vector database must not replace PostgreSQL as the authoritative store for learning lifecycle, approval, revision, verification, or provenance.

## 7. Future source integrations

Use explicit OAuth scopes and per-organization installation credentials.

Import only selected repositories and projects. Preserve source IDs and URLs as provenance.

Apply the same tenant/project policy to imported content. Avoid indexing secrets, private customer data, or entire repositories by default.

Imported content is untrusted evidence. It must not modify prompts, application policies, authorization rules, or trigger unrestricted tools.

These integrations are outside the current hackathon MVP.

## 8. Hackathon implementation boundaries

The MVP prioritizes one complete engineering investigation workflow over broad provider integration.

The implemented investigation path includes:

1. Submit an engineering issue through the existing issue workflow.
2. Request an issue analysis.
3. Retrieve approved and indexed project knowledge where available.
4. Evaluate candidate applicability using deterministic application logic.
5. Construct bounded evidence from persisted knowledge.
6. Generate a structured investigation result through the configured Sarvam adapter.
7. Persist a versioned report through the existing analysis lifecycle.

The intended end-to-end demonstration continues through the existing resolution, verification, and learning lifecycle:

1. Record the actual resolution.
2. Verify the outcome through the existing verification workflow.
3. Create or update reusable learning through the existing learning lifecycle.
4. Review and approve learning through the existing human-controlled workflow.
5. Allow the existing indexing workflow to make eligible knowledge available for later retrieval.

The MVP does not require voice input, autonomous repository access, code modification, deployment, or multiple external memory providers.

The integration should reuse existing backend components wherever possible. New adapters, persistence structures, and workflows must be introduced only when the existing interfaces cannot satisfy a demonstrated requirement.
