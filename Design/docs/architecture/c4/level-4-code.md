# C4 Level 4 — Code-Level Boundaries

**Status:** Implementation-aligned
**Version:** 0.6.0

This document describes the verified Java package structure and implementation boundaries relevant to the current backend. It distinguishes implemented classes and contracts from capabilities that remain future work.

The package tree is intentionally focused on issue analysis, investigation, knowledge retrieval, and indexing. It is not a complete inventory of every class in the application.

## 1. Actual package structure

```text
com.neversolvetwice
|
+-- common/
|   +-- Shared application infrastructure
|
+-- identity/
|   +-- Identity, authentication and user management
|
+-- organization/
|   +-- Organization and membership management
|
+-- project/
|   +-- Project and project membership management
|
+-- issue/
|   |
|   +-- ai/
|   |   +-- adapter/
|   |   |   +-- SarvamChatModelAdapter
|   |   |   +-- OpenAiCompatibleChatModelAdapter
|   |   |
|   |   +-- config/
|   |   |   +-- AiClientConfig
|   |   |   +-- ChatModelProperties
|   |   |   +-- EmbeddingProperties
|   |   |
|   |   +-- model/
|   |   |   +-- InvestigationEvidence
|   |   |   +-- IssueAnalysisInput
|   |   |   +-- IssueAnalysisResult
|   |   |   +-- IssueInvestigationReport
|   |   |   +-- KnowledgeApplicability
|   |   |   +-- KnowledgeApplicabilityAssessment
|   |   |   +-- KnowledgeRetrievalMode
|   |   |
|   |   +-- port/
|   |   |   +-- ChatModelPort
|   |   |
|   |   +-- service/
|   |       +-- InvestigationEvidenceFactory
|   |       +-- KnowledgeApplicabilityEvaluator
|   |
|   +-- controller/
|   |   +-- IssueAnalysisController
|   |
|   +-- dto/
|   |   +-- IssueAnalysisResponse
|   |
|   +-- entity/
|   |   +-- Issue
|   |   +-- IssueAnalysis
|   |   +-- IssueAnalysisStatus
|   |
|   +-- repository/
|   |   +-- IssueAnalysisRepository
|   |   +-- IssueRepository
|   |
|   +-- service/
|   |   +-- IssueAnalysisService
|   |   +-- IssueAnalysisLifecycleService
|   |   +-- IssueAnalysisExecutionService
|   |   +-- IssueAnalysisHeartbeatService
|   |   +-- ClaimedIssueAnalysis
|   |
|   +-- worker/
|       +-- IssueAnalysisWorker
|       +-- config/
|
+-- knowledge/
|   |
|   +-- adapter/
|   |   +-- OpenAiCompatibleEmbeddingAdapter
|   |
|   +-- config/
|   |   +-- Knowledge worker configuration
|   |
|   +-- controller/
|   |   +-- KnowledgeRetrievalController
|   |   +-- LearningProposalController
|   |
|   +-- dto/
|   |   +-- KnowledgeSearchResult
|   |   +-- KnowledgeInvestigationSearchResult
|   |   +-- Learning detail, proposal and provenance DTOs
|   |
|   +-- entity/
|   |   +-- LearningProposal
|   |   +-- LearningReview
|   |   +-- OutboxEvent
|   |   +-- ClaimedOutboxEvent
|   |   +-- KnowledgeIndexingTask
|   |
|   +-- model/
|   |   +-- EmbeddingResult
|   |   +-- KnowledgeSearchMode
|   |
|   +-- port/
|   |   +-- EmbeddingPort
|   |
|   +-- repository/
|   |   +-- KnowledgeRetrievalRepository
|   |   +-- KnowledgeEmbeddingRepository
|   |   +-- LearningProposalRepository
|   |   +-- LearningReviewRepository
|   |   +-- OutboxEventRepository
|   |
|   +-- service/
|   |   +-- KnowledgeRetrievalService
|   |   +-- LearningProposalService
|   |   +-- KnowledgeIndexingPreparationService
|   |   +-- KnowledgeIndexingFinalizationService
|   |   +-- OutboxEventClaimService
|   |   +-- OutboxEventLeaseService
|   |   +-- OutboxEventHeartbeatService
|   |   +-- OutboxEventFailureService
|   |
|   +-- worker/
|       +-- KnowledgeIndexingWorker
```

The AI investigation models and services live under `issue.ai`. The execution service itself remains in `issue.service` and composes the existing issue-analysis lifecycle with knowledge retrieval and the AI provider boundary.

## 2. Existing provider boundaries

### ChatModelPort

Package:

`com.neversolvetwice.issue.ai.port`

The current interface preserves the original single-input method and provides an evidence-aware default overload:

```java
public interface ChatModelPort {

    IssueAnalysisResult analyze(IssueAnalysisInput input);

    default IssueAnalysisResult analyze(
            IssueAnalysisInput input,
            List<InvestigationEvidence> evidence) {

        if (evidence == null) {
            throw new NullPointerException(
                    "Investigation evidence cannot be null.");
        }

        return analyze(input);
    }

    String providerName();

    String modelName();
}
```

Responsibilities:

- Provide a provider-independent boundary for issue analysis.
- Preserve compatibility with implementations of the original `analyze(input)` contract.
- Allow investigation execution to supply retrieved evidence through `analyze(input, evidence)`.
- Expose provider and model metadata.
- Keep provider-specific HTTP, authentication, and request-format details inside adapters.

Both current chat adapters override the evidence-aware method. They also retain the original method, delegating it to the evidence-aware method with an empty evidence list.

The default evidence-aware overload preserves compatibility by delegating to `analyze(input)` after checking that evidence is non-null. It does not guarantee that every implementation consumes evidence. Both current chat adapters override this overload and include supplied evidence in their prompts.

### Chat model implementations

| Implementation | Responsibility |
|---|---|
| `SarvamChatModelAdapter` | Calls the configured Sarvam chat API and converts its structured response into `IssueAnalysisResult`. |
| `OpenAiCompatibleChatModelAdapter` | Calls an OpenAI-compatible chat API and converts its response into `IssueAnalysisResult`. |

The adapters are selected through chat configuration. Sarvam is the configured hackathon provider; the OpenAI-compatible adapter remains available as an alternative.

The adapters construct prompts containing issue details and supplied historical evidence. They treat issue fields and retrieved knowledge as untrusted reference data and instruct the model to respect the deterministic applicability assessment.

The adapters deserialize the model response into `IssueAnalysisResult`. The Sarvam adapter additionally requests a strict JSON schema and rejects empty or truncated responses.

The model output does not contain an implemented, independently validated mapping from each generated claim to a specific evidence identifier.

### EmbeddingPort

Package:

`com.neversolvetwice.knowledge.port`

Current contract:

```java
public interface EmbeddingPort {

    EmbeddingResult embed(String text);

    String providerName();

    String modelName();
}
```

Responsibilities:

- Convert knowledge documents and search queries into embeddings.
- Expose embedding provider and model metadata.
- Keep embedding provider details outside knowledge services.

`OpenAiCompatibleEmbeddingAdapter` implements this boundary. Embedding configuration and provider selection are independent of chat reasoning configuration.

Chat reasoning and embedding generation are separate capabilities. The chat adapter does not implement `EmbeddingPort`, and the embedding adapter does not implement `ChatModelPort`.

## 3. Existing issue-analysis execution boundary

The existing durable issue-analysis workflow is also the execution mechanism for AI-assisted investigation.

| Class | Responsibility |
|---|---|
| `IssueAnalysisController` | Exposes issue-analysis HTTP endpoints. |
| `IssueAnalysisService` | Coordinates analysis requests. |
| `IssueAnalysisLifecycleService` | Manages claims, leases, completion and failure. |
| `IssueAnalysisExecutionService` | Composes retrieval, evidence construction, model invocation and report persistence. |
| `IssueAnalysisHeartbeatService` | Maintains the execution heartbeat. |
| `IssueAnalysisWorker` | Processes durable issue-analysis jobs. |
| `ClaimedIssueAnalysis` | Carries the claimed job, claim token, requester and issue context. |
| `IssueAnalysis` | Persists durable analysis state and result. |

### Current execution flow

```text
IssueAnalysisWorker
        |
        v
IssueAnalysisExecutionService
        |
        +----> IssueAnalysisLifecycleService
        |              |
        |              +----> Claim / Complete / Fail
        |
        +----> IssueAnalysisHeartbeatService
        |
        +----> KnowledgeRetrievalService
        |              |
        |              v
        |       KnowledgeInvestigationSearchResult
        |
        +----> InvestigationEvidenceFactory
        |              |
        |              v
        |       KnowledgeApplicabilityEvaluator
        |
        +----> ChatModelPort.analyze(input, evidence)
        |              |
        |              v
        |       IssueAnalysisResult
        |
        +----> IssueInvestigationReport
                       |
                       v
                ObjectMapper serialization
                       |
                       v
                IssueAnalysisLifecycleService.complete(...)
```

The execution service performs the following operations:

1. Processes an already claimed analysis or claims a specific queued analysis for direct execution.
2. Starts heartbeat handling for the claimed job.
3. Builds a retrieval query from the issue title, description and available contextual fields.
4. Calls `KnowledgeRetrievalService.searchForInvestigationWithMode(...)` using the persisted organization, project and requester identifiers.
5. Converts retrieved knowledge records into `InvestigationEvidence` using `InvestigationEvidenceFactory`.
6. Maps the retrieval result's `HYBRID` or `LEXICAL` mode into the investigation report's retrieval mode.
7. Calls `ChatModelPort.analyze(input, evidence)`.
8. Creates and serializes an `IssueInvestigationReport`.
9. Persists the serialized report through the existing issue-analysis lifecycle.
10. Marks the analysis failed through the lifecycle if retrieval, evidence construction, model invocation or serialization fails.

Heartbeat cancellation occurs in the execution cleanup path. The existing claim token, lease and failure-handling mechanisms remain in use.

There is no separate investigation job queue or independent investigation orchestration service. The composition currently lives in `IssueAnalysisExecutionService`.

## 4. Existing investigation models and services

### KnowledgeApplicabilityEvaluator

Package:

`com.neversolvetwice.issue.ai.service`

Evaluates a retrieved knowledge record against the current issue using deterministic component and version checks.

Implemented outcomes:

| Outcome | Meaning |
|---|---|
| `SUPPORTING` | Components match and no version restriction exists, or the issue version matches an affected version. |
| `RELATED` | Both components are present but differ. |
| `NOT_APPLICABLE` | Components match, but the issue version is outside the listed affected versions. |
| `UNKNOWN` | Component information is incomplete, or a required issue version is unavailable. |

The evaluator does not currently compare error signatures or environments. Retrieval similarity alone is not treated as proof of applicability.

### InvestigationEvidenceFactory

Package:

`com.neversolvetwice.issue.ai.service`

Responsibilities:

- Receive the issue input and a retrieved knowledge record.
- Delegate applicability evaluation to `KnowledgeApplicabilityEvaluator`.
- Construct an immutable `InvestigationEvidence` record.
- Include the learning identifier and revision alongside the historical knowledge fields and applicability assessment.

### InvestigationEvidence

Package:

`com.neversolvetwice.issue.ai.model`

The evidence record contains:

- Learning identifier and revision.
- Applicability outcome and explanation.
- Problem, symptoms and component.
- Root cause and resolution steps.
- Preconditions and affected versions.
- Verification, limitations and rollback information.
- Tags.

The evidence record carries the canonical learning identifier and revision. It does not itself contain review-history references or an explicit source-resolution identifier.

### IssueInvestigationReport

Package:

`com.neversolvetwice.issue.ai.model`

The versioned report contains:

- `schemaVersion`
- `analysis`
- `retrievalMode`
- `evidence`

The current schema version is `1`.

The nested `analysis` field contains the structured `IssueAnalysisResult`. The retrieval mode is either `HYBRID` or `LEXICAL`.

The report is serialized and stored through the existing `IssueAnalysis.result` persistence contract. The API continues to expose the result through its existing response field rather than introducing a separate report endpoint or persistence workflow.

Provider and model metadata continue to be maintained by the existing issue-analysis lifecycle and entity fields; they are not report fields in the current schema.

## 5. Existing knowledge retrieval boundary

`KnowledgeRetrievalService` is the application-level entry point for authorized knowledge browsing, searching and detail retrieval.

Its responsibilities include:

- Authorizing organization and project access.
- Validating search input and pagination.
- Obtaining an embedding provider when configured and available.
- Validating embedding dimensions.
- Constructing the embedding model identifier.
- Calling `KnowledgeRetrievalRepository`.
- Returning knowledge records and provenance.
- Providing a separate investigation search result that includes the selected search mode.

### Investigation retrieval modes

The investigation search supports two modes:

| Mode | Behavior |
|---|---|
| `HYBRID` | Uses the configured embedding provider and the hybrid retrieval path. |
| `LEXICAL` | Uses PostgreSQL full-text retrieval without generating a query embedding. |

For investigation searches, lexical retrieval is used when embeddings are disabled, incompletely configured, or no `EmbeddingPort` implementation is available.

If an available embedding provider throws an exception during embedding generation, that exception propagates and the analysis fails. The current implementation does not catch such runtime failures and retry with lexical search.

The regular knowledge semantic-search API retains its separate behavior: it returns service unavailable when semantic search is not configured. The investigation-specific lexical fallback does not change that public API contract.

### Authorization boundary

Investigation retrieval uses the persisted requester identifier from the claimed analysis. `KnowledgeRetrievalService` performs authorization directly through organization, organization-membership, project and project-membership repositories.

It does not delegate this check to identity, organization or project application services.

Authorization failures are not converted into empty search results. An empty evidence list represents a successful retrieval that found no matching knowledge.

The retrieval service also uses knowledge, review, issue, resolution and verification repositories for its detail and provenance operations.

## 6. Existing knowledge indexing boundary

The existing indexing workflow uses the outbox and durable worker pattern.

```text
Learning approval
       |
       v
OutboxEvent
       |
       v
OutboxEventClaimService
       |
       v
KnowledgeIndexingWorker
       |
       +----> OutboxEventHeartbeatService
       |
       v
KnowledgeIndexingPreparationService.prepare(...)
       |
       |  Validate event, lease, approved revision
       |  Build document and content hash
       v
KnowledgeIndexingTask
       |
       v
EmbeddingPort.embed(document)
       |
       v
EmbeddingResult
       |
       v
KnowledgeIndexingFinalizationService.finalizeIndexing(...)
       |
       |  Validate task, model and dimensions
       |  Upsert embedding projection
       |  Mark proposal indexed
       |  Mark outbox event processed
       v
PostgreSQL + pgvector

On runtime failure:
KnowledgeIndexingWorker
       |
       v
OutboxEventFailureService
```

KnowledgeIndexingWorker coordinates event processing, embedding generation, heartbeat handling and failure handling.

KnowledgeIndexingPreparationService validates the claimed event and current approved learning revision, then builds the embedding document and content hash. Its transaction completes before the embedding provider is invoked.

The worker calls EmbeddingPort.embed(...) outside that preparation transaction.

KnowledgeIndexingFinalizationService validates the task, embedding model and dimensions. It then updates the embedding projection, learning indexing status and outbox event in one database transaction.

Supporting services manage event claiming, leases, heartbeats and failures.

The indexing worker is enabled only when both knowledge worker processing and embedding generation are enabled.

Investigation execution reuses the existing indexed knowledge. It does not create a second indexing workflow or bypass the approval and indexing eligibility rules.

## 7. Implemented boundaries and future work

The following capabilities are implemented:

- Sarvam and OpenAI-compatible chat adapters behind `ChatModelPort`.
- Independent embedding provider boundary through `EmbeddingPort`.
- Evidence-aware model invocation from the existing issue-analysis execution service.
- Investigation-specific `HYBRID` and `LEXICAL` retrieval modes.
- Requester-aware organization and project authorization during background retrieval.
- Deterministic component and version applicability evaluation.
- Structured evidence construction with learning identifiers and revisions.
- Versioned investigation report serialization and persistence through `IssueAnalysis.result`.
- Reuse of the existing issue-analysis lifecycle, worker, heartbeat and failure handling.

The following are not implemented as part of the current investigation contract:

- A separate investigation orchestration service or job queue.
- Error-signature or environment-based applicability evaluation.
- Runtime embedding-exception fallback to lexical search.
- Explicit validation linking model-generated claims to supplied evidence identifiers.
- A separate investigation-report persistence model or API contract.
- Model authority to approve knowledge, verify resolutions or modify application code.

Any future enhancement must preserve the existing organization and project boundaries, requester authorization, durable execution lifecycle and human-controlled approval and verification workflows.

## 8. Interfaces not currently implemented

The following interfaces appeared in earlier architectural proposals but are not present in the inspected Java source:

- `KnowledgeSearchPort`
- `KnowledgeIndexPort`

The current application uses `KnowledgeRetrievalService`, `KnowledgeRetrievalRepository`, `KnowledgeIndexingPreparationService`, `KnowledgeIndexingFinalizationService`, and the existing indexing worker for these responsibilities.

Do not introduce additional interfaces solely to match an earlier illustrative architecture. Add a new port only when a concrete implementation requirement demonstrates that the existing boundaries are insufficient.

## 9. Implementation constraints

- Organization and project scope must be preserved throughout background investigation.
- The persisted requester identity must be used when reauthorizing knowledge access.
- Authorization failures must not be interpreted as empty search results.
- Retrieved knowledge must satisfy existing approval and indexing eligibility rules.
- Applicability assessments must remain deterministic and distinct from model-generated conclusions.
- Model outputs are untrusted and must undergo structured deserialization and validation.
- The current implementation does not independently validate model-generated claim-to-evidence references.
- Investigation reports must not be treated as verified resolutions.
- The language model cannot approve or publish knowledge, establish verification, modify source code, execute shell commands, deploy software or access arbitrary URLs.
- Existing issue-analysis claim tokens, leases, heartbeats and failure handling must remain intact.
- Existing resolution, verification, review, learning and indexing workflows remain authoritative.
- New persistence should be introduced only when the existing `IssueAnalysis.result` JSONB and lifecycle cannot safely represent the required report contract.
