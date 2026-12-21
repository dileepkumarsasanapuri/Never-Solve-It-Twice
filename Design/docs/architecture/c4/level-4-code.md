# C4 Level 4 — Code-Level Boundaries

Illustrative package layout; exact names may change during implementation.

```text
com.neversolveitwice
  identity/       User, Organization, Membership, AuthController
  project/        Project, ProjectMembership, ProjectPolicy
  issue/          Issue, IssueService, IssueController
  resolution/     Resolution, VerificationRecord, ResolutionService
  knowledge/      Learning, LearningProposal, Approval, KnowledgeService
  retrieval/      RetrievalService, ApplicabilityEvaluator, SearchRepository
  ai/             ChatModelPort, EmbeddingPort, PromptRedactor, OutputValidator
  workflow/       IssueWorkflowOrchestrator, AgentExecution, WorkflowState
  indexing/       OutboxEvent, OutboxPublisher, EmbeddingIndexWorker
  audit/          AuditEvent, AuditService
  shared/         Clock, IDs, ErrorContract, CorrelationId
```

## Core interfaces

```java
public interface EmbeddingPort {
    EmbeddingResult embed(EmbeddingRequest request);
}

public interface ChatModelPort {
    StructuredModelResult generate(StructuredModelRequest request);
}

public interface KnowledgeSearchPort {
    SearchPage search(AuthorizedSearchRequest request);
}

public interface KnowledgeIndexPort {
    void upsert(ApprovedLearningDocument document);
    void deactivate(String learningId, long revision);
}
```

The first `KnowledgeSearchPort` and `KnowledgeIndexPort` implementation is PostgreSQL/pgvector. Avoid an over-general `MemoryService` that mixes search, approval, lifecycle, and external provider semantics. Domain state belongs to application services; adapters handle indexing/search mechanics.

## Rules

- Do not pass an unscoped search request to a repository.
- Include organization ID and allowed project IDs in the query contract.
- Do not return JPA entities directly from controllers.
- Model outputs are untrusted input: validate schema, size, IDs, and allowed fields.
- Use optimistic version/revision checks for learning edits and indexing.
