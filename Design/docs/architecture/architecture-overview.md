# Never Solve It Twice — Architecture Overview

**Document status:** Implementation-aligned
**Last reviewed:** 2026-12-27
**Version:** 0.6.0

## 1. Purpose

Never Solve It Twice is a developer-support memory system that helps engineering teams preserve verified solutions to recurring technical problems and reuse that knowledge during future investigations.

The system combines:

- Structured issue and resolution records.
- Human-reviewed, project-scoped engineering knowledge.
- Verification-backed knowledge publication.
- Hybrid knowledge retrieval using PostgreSQL full-text search and pgvector.
- Bounded AI-assisted issue investigation using Sarvam AI.
- Durable background processing for analysis and knowledge indexing.

The objective is not to replace developers or create an autonomous coding agent. It is to reduce repeated investigation by making previously verified engineering knowledge discoverable and useful.

## 2. Architectural Principles

### 2.1 Modular monolith

The backend is implemented as a modular Spring Boot application.

Domain responsibilities are separated into modules while sharing one deployable application and a PostgreSQL database.

The current backend uses:

- Java 21.
- Spring Boot 3.5.x.
- Maven.
- PostgreSQL 17.
- Flyway database migrations.
- Spring Data JPA.
- Testcontainers for integration testing.

### 2.2 PostgreSQL as the source of truth

PostgreSQL stores the system's authoritative data, including:

- Identity and organization membership.
- Projects and project membership.
- Issues and resolutions.
- Verification records.
- Learning proposals and review history.
- Issue-analysis jobs and their results.
- Outbox events and indexing state.
- Knowledge embeddings.

PostgreSQL full-text search and pgvector support knowledge retrieval. A separate vector database is not required by the current architecture.

### 2.3 Explicit authorization boundaries

Organization membership does not automatically grant access to every project in that organization.

Operations involving project knowledge must validate the relevant organization, project, and user membership.

Background investigation processing retains the original requester's identity and uses it when performing project-scoped retrieval. Background execution must not bypass normal authorization rules.

### 2.4 Human-controlled knowledge lifecycle

AI-generated investigation results are advisory.

The system does not allow the AI model to:

- Verify or resolve issues.
- Approve or publish learning proposals.
- Modify source code.
- Execute shell commands.
- Deploy applications.
- Access arbitrary URLs or invoke arbitrary tools.

Knowledge publication remains governed by the existing verification and human-review workflows.

## 3. Backend Capabilities

The following capabilities are implemented in the backend.

### 3.1 Identity and access

The identity module provides registration, login, access-token authentication, refresh-token rotation, and logout.

Organization and project membership determine which resources a user can access.

Role-based permissions distinguish ordinary project participation from review and administrative responsibilities.

### 3.2 Issue and resolution lifecycle

The issue module supports recording and retrieving project issues and their associated analysis and resolution information.

Resolution and verification are separate lifecycle concerns. A recorded resolution is not automatically equivalent to a verified resolution.

Verification outcomes are represented explicitly, preserving the distinction between successful verification, failed verification, and withdrawn resolutions.

### 3.3 Learning proposals and review

Verified engineering knowledge can be converted into learning proposals.

The knowledge lifecycle includes:

- Proposal creation.
- Human review.
- Approval or rejection.
- Revision tracking.
- Asynchronous indexing.
- Indexing status tracking.

Only approved knowledge whose current revision has been successfully indexed is eligible for normal knowledge retrieval.

### 3.4 Knowledge indexing

Knowledge indexing is performed asynchronously through the existing outbox and worker architecture.

The indexing workflow prepares the knowledge content, obtains an embedding through the embedding boundary, and persists the resulting vector alongside its model identity and content metadata.

Revision-aware indexing prevents an older revision from overwriting a newer indexed revision.

Indexing status is tracked independently from the human approval lifecycle.

### 3.5 Knowledge retrieval

The backend supports project-scoped knowledge retrieval using:

- PostgreSQL full-text search.
- pgvector-based vector search.
- Hybrid retrieval when embedding support is available.
- Lexical retrieval as an investigation fallback when embeddings are disabled, incompletely configured, or the embedding adapter is unavailable.

The investigation retrieval modes currently implemented are:

- `HYBRID`
- `LEXICAL`

The public knowledge-search endpoint retains its existing contract and can return an unavailable-service response when embedding functionality is unavailable. The lexical fallback described here is used by the issue-investigation workflow.

An empty result set is a successful retrieval operation with no matching evidence. It is not a separate retrieval mode.

If an available embedding adapter throws an error while generating an embedding, that error currently propagates and the issue analysis fails. Runtime embedding exceptions do not automatically trigger lexical fallback.

## 4. AI-Assisted Investigation

### 4.1 Purpose and boundaries

AI-assisted investigation helps developers reason about an issue using relevant, previously approved engineering knowledge.

It is implemented as an extension of the existing issue-analysis workflow, not as a separate autonomous agent or independent investigation queue.

The existing durable `IssueAnalysis` lifecycle remains responsible for scheduling, claiming, executing, and completing analysis jobs.

### 4.2 Investigation execution

The implemented execution flow is:

1. A user requests issue analysis.
2. The existing issue-analysis lifecycle queues the job.
3. A worker claims the job and starts its heartbeat.
4. The execution service constructs a retrieval query from the issue title, description, and available context.
5. The retrieval service authorizes the persisted requester against the organization and project.
6. Relevant approved and indexed knowledge is retrieved using hybrid or lexical retrieval.
7. Retrieved knowledge is converted into bounded investigation evidence.
8. The evidence and issue context are supplied to the configured chat model through `ChatModelPort`.
9. The structured model result is wrapped in a versioned investigation report.
10. The report is serialized and persisted through the existing issue-analysis completion lifecycle.

Retrieval, evidence construction, model invocation, and report serialization failures cause the analysis to fail through the existing failure lifecycle.

### 4.3 Investigation retrieval modes

The investigation workflow records the retrieval mode used:

| Mode | Meaning |
|---|---|
| `HYBRID` | Vector and lexical retrieval are used together. |
| `LEXICAL` | PostgreSQL full-text retrieval is used without vector retrieval. |

Lexical retrieval is selected when embedding functionality is disabled, incompletely configured, or no embedding adapter is available.

An embedding-generation exception from an available adapter is not currently treated as an automatic fallback condition.

### 4.4 Deterministic applicability evaluation

Retrieved knowledge is evaluated against the current issue before it is supplied as investigation evidence.

The evaluator currently produces these outcomes:

- `SUPPORTING`
- `RELATED`
- `NOT_APPLICABLE`
- `UNKNOWN`

The current rules are deliberately limited:

- A different nonblank component is classified as `RELATED`.
- Missing component information can result in `UNKNOWN`.
- When both issue and knowledge version information are available, a nonmatching issue version can result in `NOT_APPLICABLE`.
- Missing issue-version information can result in `UNKNOWN`.
- Knowledge without specified affected versions can be classified as `SUPPORTING` when the component checks do not contradict it.
- Matching component and version information can be classified as `SUPPORTING`.

These outcomes are deterministic application logic. They are not model-generated decisions.

The evaluator does not currently perform comprehensive error-signature or environment matching.

### 4.5 Bounded investigation evidence

The evidence factory converts retrieved knowledge into structured evidence records.

Each `InvestigationEvidence` record contains:

- Learning ID.
- Knowledge revision.
- Applicability outcome and explanation.
- Problem description.
- Symptoms.
- Component.
- Root cause.
- Resolution steps.
- Preconditions.
- Affected versions.
- Verification information.
- Limitations.
- Rollback information.
- Tags.

The evidence collection is bounded by the investigation retrieval limit.

The model receives the evidence as contextual input. Although learning IDs and revisions are included in that context, the current output schema does not provide explicit claim-to-evidence references or validate every generated claim against an evidence identifier.

### 4.6 Versioned investigation report

The analysis result is persisted as a versioned report.

The current report contains:

- `schemaVersion`
- `analysis`
- `retrievalMode`
- `evidence`

The current schema version is `1`.

The nested `analysis` object contains the structured model result:

- Summary.
- Probable root cause.
- Contributing factors.
- Investigation steps.
- Suggested fixes.
- Confidence.

An illustrative report is:

```json
{
  "schemaVersion": 1,
  "analysis": {
    "summary": "Example investigation summary",
    "probableRootCause": "Example probable root cause",
    "contributingFactors": [],
    "investigationSteps": [],
    "suggestedFixes": [],
    "confidence": 0.92
  },
  "retrievalMode": "HYBRID",
  "evidence": []
}
```

Provider and model metadata are maintained in the existing issue-analysis fields rather than being required fields inside this report structure.

The existing API response continues to expose the serialized result through its `result` field.

## 5. AI Provider Architecture

### 5.1 Chat model boundary

The application uses `ChatModelPort` as the boundary between investigation orchestration and chat-model providers.

The investigation execution service supplies the issue input and retrieved evidence through this boundary.

Provider-specific HTTP requests and response parsing remain inside adapter implementations.

### 5.2 Implemented chat providers

The backend currently contains:

- `SarvamChatModelAdapter`
- `OpenAiCompatibleChatModelAdapter`

The Sarvam adapter is configured through application properties and uses the Sarvam chat-completions HTTP endpoint.

The current hackathon configuration uses:

- Provider: `sarvam`
- Model: `sarvam-105b`
- Base URL: `https://api.sarvam.ai/v2`

The adapter uses the `api-subscription-key` authentication header and requests structured JSON output using the existing six-field analysis schema.

The OpenAI-compatible adapter remains available as an alternative provider implementation.

Provider selection is configuration-driven. API credentials are supplied through environment configuration and must not be committed to source control.

### 5.3 Embedding boundary

Knowledge embeddings use a separate `EmbeddingPort`.

The chat-model provider and embedding provider are independent configuration concerns. Selecting Sarvam for chat reasoning does not imply that Sarvam is used for embeddings.

The current embedding adapter uses an OpenAI-compatible embedding API.

This separation allows the chat and embedding implementations to evolve independently.

## 6. Background Processing

The backend uses durable asynchronous processing for long-running operations.

### 6.1 Issue analysis

Issue analysis uses the existing job lifecycle, worker claim mechanism, and lease/heartbeat behavior.

The investigation workflow executes inside this lifecycle rather than introducing a second queue.

### 6.2 Knowledge indexing

Knowledge indexing uses the transactional outbox pattern.

Domain changes and their corresponding outbox events are persisted so that indexing can be performed asynchronously.

The indexing worker claims events, processes the relevant knowledge revision, and updates indexing state.

Revision-aware persistence prevents stale indexing work from replacing newer knowledge.

## 7. Data Ownership and Visibility

Knowledge is scoped to its organization and project.

Project membership is required for project-level knowledge operations. Organization-level administrative privileges alone do not automatically grant project access.

Knowledge retrieval is restricted to the authorized project and to eligible approved, indexed knowledge.

The database remains the authoritative source for lifecycle state, approval history, verification information, and indexing state.

The vector representation is an additional retrieval structure, not a replacement for the canonical knowledge record.

## 8. Current Architecture and Future Work

### 8.1 Implemented

- Modular Spring Boot backend.
- PostgreSQL-backed identity, organization, project, issue, and knowledge domains.
- Authentication and refresh-token lifecycle.
- Issue and resolution verification workflows.
- Human-reviewed learning proposals.
- Transactional outbox-based knowledge indexing.
- PostgreSQL full-text and pgvector retrieval.
- Separate chat and embedding provider boundaries.
- Sarvam chat-model adapter.
- OpenAI-compatible chat and embedding adapters.
- Durable issue-analysis execution.
- Requester-authorized investigation retrieval.
- Lexical fallback for specified embedding-unavailable conditions.
- Deterministic knowledge applicability evaluation.
- Structured investigation evidence.
- Versioned investigation report persistence.

### 8.2 Future work

The following are not claimed as completed capabilities:

- Frontend application and user-facing investigation experience.
- Saaras speech integration.
- More comprehensive applicability evaluation using error signatures and environment information.
- Explicit model-generated evidence references and claim-to-evidence validation.
- Lexical fallback when an available embedding provider throws a runtime exception.
- Additional provider implementations and provider-specific operational hardening.
- Sensitive-data redaction and broader prompt-safety controls where not already implemented.
- Expanded observability, usage telemetry, and operational reporting.
- Deployment automation and production infrastructure hardening.
- External developer-tool integrations.

Future work must preserve the existing authorization, human-review, verification, and AI-advisory boundaries.

## 9. Architectural Summary

Never Solve It Twice is a modular developer-support memory system built around PostgreSQL-backed engineering knowledge.

Verified and approved knowledge is indexed asynchronously and retrieved within project authorization boundaries. During issue investigation, the existing durable analysis workflow retrieves relevant knowledge, evaluates applicability deterministically, constructs bounded evidence, and invokes a configured chat model through a provider-independent port.

Sarvam AI provides the current hackathon reasoning integration. The resulting structured analysis is persisted with its retrieval mode and evidence in a versioned report.

The system assists developers with investigation while keeping verification, approval, and engineering decisions under human control.