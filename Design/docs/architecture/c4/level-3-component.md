# C4 Level 3 — Backend Components

**Status:** Implementation-aligned
**Last reviewed:** 2026-12-27

```mermaid
flowchart TB
    Developer[Developer / API Client] --> Controllers[REST Controllers]

    subgraph Backend["Spring Boot Modular Monolith"]

        subgraph Access["Identity and Access"]
            Identity[Identity and Membership Services]
            Organization[Organization Services]
            Project[Project Services]
            OrgRepos[Organization and Membership Repositories]
            ProjectRepos[Project and Membership Repositories]
        end

        subgraph IssueManagement["Issue Management"]
            IssueController[Issue Controller]
            AnalysisController[Issue Analysis Controller]
            IssueService[Issue Service]
            AnalysisService[Issue Analysis Service]
            Lifecycle[Issue Analysis Lifecycle]
            Worker[Issue Analysis Worker]
            Execution[Issue Analysis Execution Service]
        end

        subgraph Investigation["Investigation Components"]
            Retrieval[Knowledge Retrieval Service]
            Applicability[Knowledge Applicability Evaluator]
            EvidenceFactory[Investigation Evidence Factory]
            ChatPort[ChatModelPort]
            Report[Versioned Investigation Report]
        end

        subgraph KnowledgeManagement["Knowledge Management"]
            ProposalController[Learning Proposal Controller]
            ProposalService[Learning Proposal Service]
            ReviewService[Learning Review Service]
            RetrievalRepo[Knowledge Retrieval Repository]
            EmbeddingRepo[Knowledge Embedding Repository]
            ProposalReviewRepos[Learning Proposal and Review Repositories]
            IssueProvenanceRepos[Issue, Resolution and Verification Repositories]
        end

        subgraph Indexing["Knowledge Indexing"]
            Outbox[Outbox Event]
            IndexWorker[Knowledge Indexing Worker]
            IndexPreparation[Knowledge Indexing Preparation Service]
            IndexFinalization[Knowledge Indexing Finalization Service]
            EmbeddingPort[EmbeddingPort]
        end

        subgraph AI["AI Provider Adapters"]
            SarvamAdapter[Sarvam Chat Model Adapter]
            OpenAIAdapter[OpenAI-Compatible Chat Model Adapter]
            SarvamAPI[Sarvam AI API]
            ChatAPI[OpenAI-Compatible Chat API]
            EmbeddingAdapter[OpenAI-Compatible Embedding Adapter]
            EmbeddingAPI[Embedding Provider API]
        end

        Database[(PostgreSQL + pgvector + FTS)]
    end

    Controllers --> Identity
    Controllers --> Organization
    Controllers --> Project
    Controllers --> IssueController
    Controllers --> AnalysisController
    Controllers --> ProposalController

    OrgRepos --> Database
    ProjectRepos --> Database

    IssueController --> IssueService
    IssueProvenanceRepos --> Database
    AnalysisController --> AnalysisService
    AnalysisService --> Lifecycle

    Worker --> Lifecycle
    Worker --> Execution
    Execution --> Lifecycle
    Execution --> Retrieval
    Execution --> EvidenceFactory
    Execution --> ChatPort
    Execution --> Report

    EvidenceFactory --> Applicability

    Retrieval --> OrgRepos
    Retrieval --> ProjectRepos
    Retrieval --> RetrievalRepo
    Retrieval --> ProposalReviewRepos
    Retrieval --> IssueProvenanceRepos
    Retrieval --> EmbeddingPort
    RetrievalRepo --> Database

    SarvamAdapter -.->|implements| ChatPort
    OpenAIAdapter -.->|implements| ChatPort
    SarvamAdapter --> SarvamAPI
    OpenAIAdapter --> ChatAPI

    ProposalController --> ProposalService
    ProposalService --> ProposalReviewRepos
    ProposalService --> ReviewService
    ReviewService --> ProposalReviewRepos
    ReviewService --> Outbox
    ProposalReviewRepos --> Database
    Outbox --> Database

    Database --> IndexWorker
    IndexWorker --> IndexPreparation
    IndexWorker --> IndexFinalization
    IndexWorker --> EmbeddingPort
    IndexWorker --> Database

    EmbeddingAdapter -.->|implements| EmbeddingPort
    EmbeddingAdapter --> EmbeddingAPI
    IndexPreparation --> Database
    IndexFinalization --> Database

    EmbeddingRepo --> Database
```

## Component responsibilities

### Identity and access

- **Identity and Membership Services:** Manage user identity and organization membership.
- **Organization Services:** Manage organization-level operations and access.
- **Project Services:** Manage projects, project membership, roles, and project lifecycle.
- Protected application operations enforce organization and project membership. Knowledge retrieval reauthorizes the requesting user using the persisted requester context.

### Issue management

- **Issue Controller:** Expose issue creation and retrieval operations.
- **Issue Analysis Controller:** Expose issue-analysis request and result APIs.
- **Issue Service:** Manage issue operations and associated authorization.
- **Issue Analysis Service:** Authorize analysis requests and create durable issue-analysis attempts.
- **Issue Analysis Lifecycle:** Manage analysis state transitions, claims, leases, completion, and failure.
- **Issue Analysis Worker:** Claim durable analysis jobs and delegate execution.
- **Issue Analysis Execution Service:** Coordinate investigation retrieval, applicability evaluation, evidence construction, model invocation, report serialization, heartbeat, completion, and failure handling.

### Investigation components

- **Knowledge Retrieval Service:** Reauthorize the persisted requester against the organization and project using organization, organization-membership, project, and project-membership repositories. Retrieve eligible project-scoped knowledge through the knowledge retrieval repository. Supports hybrid retrieval and lexical retrieval when embeddings are disabled, incompletely configured, or no embedding adapter is available. Embedding-generation errors are propagated rather than triggering lexical fallback.
- **Knowledge Applicability Evaluator:** Apply deterministic component and affected-version matching rules. Produces `SUPPORTING`, `RELATED`, `NOT_APPLICABLE`, or `UNKNOWN` outcomes.
- **Investigation Evidence Factory:** Convert each retrieved knowledge result into a bounded, structured evidence record. Delegates deterministic applicability assessment to `KnowledgeApplicabilityEvaluator` and includes the resulting applicability classification and explanation in the evidence.
- **ChatModelPort:** Provider-neutral boundary for evidence-aware structured reasoning.
- **Versioned Investigation Report:** Data model created by the execution service to represent the serialized investigation output using schema version 1, nested analysis, retrieval mode, and persisted evidence records. The execution service serializes this report and passes it to the existing issue-analysis lifecycle for persistence in `IssueAnalysis.result`.

The execution service coordinates these components directly. They do not form a separate worker or independent investigation queue.

### Knowledge management

- **Learning Proposal Controller:** Expose learning-proposal operations.
- **Learning Proposal Service:** Manage proposal creation, retrieval, and lifecycle operations.
- **Learning Review Service:** Enforce reviewer permissions and manage approval decisions.
- **Knowledge Retrieval Repository:** Execute scoped lexical and vector retrieval against PostgreSQL.
- **Knowledge Embedding Repository:** Persist and update embedding records while protecting against older revisions overwriting newer indexed content.

Retrieval is limited to knowledge eligible for investigation and authorized within the requesting user's organization and project scope.

### Knowledge indexing

- **Outbox Event:** Persist durable events associated with knowledge lifecycle changes.
- **Knowledge Indexing Worker:** Claim and process indexing work from the outbox.
- **Knowledge Indexing Preparation Service:** Prepare the current eligible learning revision and embedding content for indexing.
- **Knowledge Indexing Finalization Service:** Complete indexing state transitions and protect against stale revision updates.
- **EmbeddingPort:** Provider-neutral boundary for generating embeddings.

Indexing remains asynchronous and separate from investigation execution. Investigation retrieval does not create a second indexing workflow.

### AI provider adapters

- **Sarvam Chat Model Adapter:** Implement `ChatModelPort` using the configured Sarvam API and model.
- **OpenAI-Compatible Chat Model Adapter:** Provide an additional configurable chat-provider implementation.
- **EmbeddingPort:** Provider-neutral boundary for embedding generation, used independently by knowledge retrieval and indexing.
- **OpenAI-Compatible Embedding Adapter:** Implement `EmbeddingPort` through an OpenAI-compatible embedding endpoint.

Chat reasoning and embedding generation are independent capabilities. Provider-specific request formats, credentials, and HTTP details remain inside adapters.

## Investigation execution flow

1. A developer submits an issue-analysis request through the authenticated API.
2. The issue-analysis service authorizes the request and persists an `IssueAnalysis` attempt, including the requesting user and project context.
3. The existing worker claims the job and delegates execution to `IssueAnalysisExecutionService`.
4. The execution service starts heartbeat handling and calls `KnowledgeRetrievalService` with the persisted organization, project, and requester identifiers.
5. Knowledge retrieval reauthorizes the requester and retrieves eligible knowledge using `HYBRID` or `LEXICAL` mode.
6. `KnowledgeApplicabilityEvaluator` evaluates each retrieved candidate using the implemented deterministic rules.
7. `InvestigationEvidenceFactory` constructs the structured evidence package.
8. `ChatModelPort` invokes the configured chat adapter with the issue context and evidence.
9. The execution service creates the versioned investigation report, serializes it, and persists it through the existing issue-analysis lifecycle.
10. Retrieval, evidence construction, model, or serialization failures follow the existing analysis failure lifecycle.

An empty evidence list is a successful retrieval result. Retrieval failures are not represented as an empty result or a separate retrieval mode.

## Implementation status and constraints

- The existing issue-analysis lifecycle, worker, execution service, knowledge retrieval, applicability evaluator, evidence factory, and report model are implemented.
- Sarvam and OpenAI-compatible chat adapters implement the existing `ChatModelPort`.
- The embedding capability is independently provided through `EmbeddingPort`.
- Knowledge proposal, review, outbox, and indexing components reuse the existing knowledge lifecycle.
- Investigation retrieval supports `HYBRID` and `LEXICAL`; runtime embedding-generation exceptions currently fail the analysis rather than triggering lexical fallback.
- The report stores persisted evidence identifiers and revisions, but explicit model-generated claim-to-evidence reference validation is not implemented.
- The API continues to expose the serialized report through the existing `IssueAnalysis` result contract.
- The model cannot mark an issue resolved or verified, approve or publish knowledge, modify source code, execute shell commands, deploy software, or access arbitrary URLs.
- Existing human review, resolution, and verification workflows remain authoritative.
- Retrieval authorization failures must not be converted into empty search results.
- Voice input, autonomous repository access, source-code modification, deployment, and external memory providers are outside the current implementation boundary.
