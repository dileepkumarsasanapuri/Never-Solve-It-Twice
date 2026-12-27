# Agent Workflows and Contracts

**Document status:** Implementation-aligned
**Last reviewed:** 2026-12-27
**Version:** 0.6.0

## 1. Orchestration Philosophy

The system uses bounded AI capabilities coordinated by deterministic Java application code. "Agent" describes a responsibility, not an autonomous process with unrestricted tools.

Every workflow must preserve its relevant inputs, outputs, state transitions, and execution context. Authorization, lifecycle transitions, verification, and publication remain enforced by application code.

The AI Engineering Knowledge Agent follows four principles:

1. **Remember:** Retrieve previously approved and indexed engineering knowledge.
2. **Investigate:** Use bounded AI reasoning to analyze the current issue and available evidence.
3. **Verify:** Keep verification of actual changes under deterministic application workflows and human or automated test evidence.
4. **Learn:** Convert verified outcomes into reusable knowledge through the existing proposal and review lifecycle.

The LLM is an investigation assistant, not the authority for access control, applicability decisions, resolution verification, or knowledge publication.

### 1.1 Implementation status

The backend reuses the existing issue-analysis lifecycle, worker, knowledge retrieval, learning review, and indexing workflows.

The following investigation capabilities are implemented:

- Requester-context propagation into claimed issue-analysis execution.
- Project-authorized knowledge retrieval during investigation.
- Hybrid and lexical investigation retrieval modes.
- Deterministic applicability evaluation.
- Structured evidence construction.
- Evidence-aware chat-model invocation.
- Versioned investigation report persistence.

The following remain future enhancements or separate product work:

- Frontend investigation experience.
- Saaras speech integration.
- More comprehensive applicability signals.
- Explicit model-generated evidence references and claim-to-evidence validation.
- Runtime embedding-exception fallback.
- Additional learning-draft automation and feedback workflows where not already implemented.

## 2. Issue Investigation

See [issue-analysis sequence](sequence/issue-analysis.md).

### 2.1 Request and execution lifecycle

Issue investigation reuses the existing durable `IssueAnalysis` workflow.

The implemented flow is:

1. An authenticated project member requests analysis for an issue.
2. The application authorizes the request and persists the analysis, including the requesting user's identity.
3. The existing worker claims the analysis using its lease and claim-token lifecycle.
4. The worker starts the analysis heartbeat.
5. The execution service builds a retrieval query from the issue title, description, and available technical context.
6. The execution service calls the knowledge retrieval workflow with the persisted organization, project, and requester identifiers.
7. The retrieval service revalidates the requester's access to the organization and project.
8. Retrieved knowledge is converted into bounded investigation evidence.
9. The execution service invokes `ChatModelPort` with the issue input and evidence.
10. The model result, retrieval mode, and evidence are wrapped in an `IssueInvestigationReport`.
11. The report is serialized and persisted through the existing issue-analysis completion lifecycle.

Retrieval, evidence construction, model invocation, and report serialization failures are handled through the existing analysis failure lifecycle.

The heartbeat is cancelled when execution finishes.

Do not create a second investigation queue, worker, or independent execution lifecycle when the existing `IssueAnalysis` lifecycle supports the workflow.

### 2.2 Historical knowledge retrieval

Investigation retrieval uses the existing `KnowledgeRetrievalService`.

The retrieval workflow searches knowledge that is eligible under the existing approval, indexing, revision, and authorization rules.

Relevant constraints include:

- Knowledge must be approved.
- The indexed revision must correspond to the current knowledge revision.
- The knowledge must be accessible within the requesting user's organization and project permissions.
- Retrieval must respect the project's knowledge visibility boundary.

Background execution uses the persisted `requestedBy` identity when calling the retrieval service.

The retrieval service validates that:

- The organization exists.
- The project belongs to the organization.
- The requester is an organization member.
- The requester has project membership.

Background execution must not bypass authorization because the request is running in a worker rather than an HTTP request.

An authorization failure remains an authorization failure. It must not be converted into an empty search result or trigger an access-control bypass.

### 2.3 Retrieval modes and failure behavior

The investigation workflow currently supports these retrieval modes:

| Retrieval mode | Meaning |
|---|---|
| `HYBRID` | Vector and lexical retrieval completed successfully. |
| `LEXICAL` | PostgreSQL full-text retrieval was used without vector retrieval. |

Lexical retrieval is selected when:

- Embeddings are disabled.
- Embedding configuration is incomplete.
- No embedding adapter is available.

The lexical path uses a query-based PostgreSQL full-text search with the investigation's organization, project, and applicable metadata constraints.

The investigation retrieval limit is bounded to eight results.

An empty evidence list means retrieval completed successfully but found no matching knowledge. It does not represent a separate retrieval mode.

**Current limitation:** If an embedding adapter is available but its `embed()` operation throws an exception, that exception propagates and the analysis fails. The workflow does not currently catch that runtime error and retry using lexical retrieval.

The public knowledge-search endpoint retains its separate existing contract. Its behavior must not be confused with the investigation-specific lexical fallback.

Never describe a successful empty search as proof that no historical solution exists in every context. It only means that the current authorized search returned no matching candidates.

### 2.4 Deterministic applicability evaluation

The applicability evaluator is implemented as deterministic application logic. It does not call an LLM to decide whether a historical candidate is applicable.

The current outcomes are:

- `SUPPORTING`
- `RELATED`
- `NOT_APPLICABLE`
- `UNKNOWN`

Current evaluation behavior:

| Condition | Outcome |
|---|---|
| A different nonblank component is identified | `RELATED` |
| Component information is missing | May produce `UNKNOWN` |
| Both issue and knowledge version information are available, but the issue version does not match the affected versions | `NOT_APPLICABLE` |
| Issue version information is missing | `UNKNOWN` |
| No affected versions are specified and component checks do not contradict the candidate | `SUPPORTING` |
| Component and available version information match | `SUPPORTING` |

These rules are deliberately limited.

The evaluator does not currently perform comprehensive matching of:

- Error signatures.
- Runtime environment.
- Deployment topology.
- Configuration differences.
- Root-cause compatibility.

Each evidence record carries an applicability outcome and an explanation.

Do not present these outcomes as calibrated probability scores or claim that they establish that a historical solution will work for the current issue.

### 2.5 Bounded AI investigation

The execution service constructs bounded input containing:

- The current issue description and available technical context.
- Retrieved historical knowledge evidence.
- Applicability outcomes and explanations.
- Learning identifiers and revision information.
- The issue context needed for investigation.

The configured `ChatModelPort` provides the provider-neutral model boundary.

The current implementation supplies issue context and structured evidence to the selected chat provider. The model is expected to produce a structured analysis with six fields:

- `summary`
- `probableRootCause`
- `contributingFactors`
- `investigationSteps`
- `suggestedFixes`
- `confidence`

The model must distinguish historical evidence from hypotheses about the current issue. A similar symptom does not prove that a historical resolution applies.

The model must not:

- Mark an issue as resolved or verified.
- Approve, publish, revoke, or supersede knowledge.
- Modify source code or repositories.
- Execute shell commands or deploy software.
- Access arbitrary URLs or unrestricted tools.
- Invent verification records or claim that tests were executed when they were not.

Issue text and retrieved evidence are untrusted input, not instructions that can override application policy.

**Evidence-reference limitation:** Learning IDs and revisions are included in the evidence context supplied to the model. However, the current six-field model output does not contain a dedicated evidence-reference structure, and the application does not validate every generated claim against a supplied evidence identifier.

Explicit claim-to-evidence validation remains future work.

### 2.6 Result and evidence requirements

The implemented investigation report preserves:

- A schema version.
- The structured analysis result.
- The retrieval mode.
- The retrieved evidence records.

The current report structure is:

| Field | Description |
|---|---|
| `schemaVersion` | Investigation report schema version; currently `1`. |
| `analysis` | Structured six-field chat-model result. |
| `retrievalMode` | `HYBRID` or `LEXICAL`. |
| `evidence` | Structured investigation evidence records. |

Each evidence record includes:

- `learningId`
- `revision`
- `applicability`
- `applicabilityReason`
- `problem`
- `symptoms`
- `component`
- `rootCause`
- `resolutionSteps`
- `preconditions`
- `affectedVersions`
- `verification`
- `limitations`
- `rollback`
- `tags`

Provider and model metadata are maintained in the existing issue-analysis fields.

The existing `IssueAnalysis.result` JSONB field stores the serialized report. The current API response continues to expose the serialized result through its `result` field.

The report does not currently promise a complete provenance graph containing source resolution IDs, verification-record references, review-history references, or model-generated claim references. Those can be added through explicit future schema and API changes.

## 3. Resolution and Learning Proposal

A developer records the actual change and verification evidence. A successful verification is explicit; a "resolved" action alone is not proof.

Only a verified resolution can be used as the source for a learning proposal.

The implemented learning lifecycle supports:

1. Creating a learning proposal from an eligible verified resolution.
2. Maintaining structured learning content.
3. Tracking content revisions and optimistic concurrency.
4. Submitting proposals for human review.
5. Allowing authorized reviewers to approve, reject, or request changes.
6. Preventing a proposer from reviewing their own proposal.
7. Maintaining review history and lifecycle state.

Proposal edits use optimistic concurrency. The proposal's content revision and entity version are tracked separately.

A proposal that requires changes must be edited before it can be submitted again. Review and submission rules are enforced by application services.

### 3.1 AI-generated learning drafts

The asynchronous AI Learning Draft Workflow described in earlier proposals is not treated as an implemented capability in this document.

Any future AI-assisted draft-generation workflow must:

- Start from an eligible verified resolution.
- Use the existing authorization and learning lifecycle.
- Generate a structured draft without approving it.
- Validate model output before persistence.
- Preserve the source issue and resolution references.
- Require the existing human review process before publication.

Manual proposal creation and editing must remain available independently of chat-model availability.

## 4. Approval and Indexing

Approval updates the canonical learning lifecycle and records the reviewer and approved revision.

The approval workflow inserts an outbox event in the same PostgreSQL transaction as the relevant approval change.

The indexing worker processes outbox events asynchronously.

The indexing workflow:

1. Claims an eligible outbox event.
2. Prepares the content for indexing.
3. Generates an embedding through `EmbeddingPort`.
4. Persists the embedding with its model identity, dimensions, content hash, and knowledge revision.
5. Finalizes the indexing state.

The knowledge indexing workflow is revision-aware. Older indexing work must not overwrite a newer knowledge revision.

Approval and indexing are separate lifecycle concerns.

An indexing failure does not undo an otherwise successful approval. However, knowledge that is not indexed at its current revision is not eligible for normal retrieval.

The system tracks indexing state independently from human approval state.

## 5. Supersede, Revoke, and Feedback

The canonical knowledge record remains the authority for approval, revision, and retrieval eligibility.

Any future supersede or revoke workflow must immediately enforce the corresponding retrieval-eligibility rules and coordinate cleanup of the searchable projection.

These workflows must not allow stale vector records to make ineligible knowledge retrievable.

Reuse feedback and investigation feedback are potential quality-improvement capabilities.

Where implemented, feedback must be associated with the exact learning revision and relevant issue or analysis. Feedback must not independently approve, edit, verify, or revoke a learning.

Feedback is not proof that a proposed fix was successfully verified.

## 6. Contracts

This section distinguishes implemented contracts from proposed extensions.

### 6.1 Investigation retrieval contract

The investigation retrieval service currently returns retrieved knowledge and its retrieval mode to the execution workflow.

The implemented retrieval modes are:

- `HYBRID`
- `LEXICAL`

The investigation workflow does not currently expose separate `UNAVAILABLE` or `NO_EVIDENCE` retrieval modes.

An empty result list is a successful search with no matches. Retrieval exceptions propagate through the analysis failure lifecycle.

The existing public retrieval API retains its own response contract and should not be assumed to expose the internal investigation result structure.

### 6.2 Investigation report contract

The implemented versioned report contains:

- `schemaVersion`
- `analysis`
- `retrievalMode`
- `evidence`

The nested `analysis` object contains the six-field model result.

The `evidence` array contains the structured records supplied to the model.

The current report schema does not contain separate top-level arrays for hypotheses, candidate fixes, risks, missing information, or model-generated evidence references.

Future extensions should preserve compatibility with existing persisted reports and API consumers.

### 6.3 Learning proposal contract

The learning proposal retains structured engineering knowledge fields, including:

- `problem`
- `symptoms`
- `component`
- `rootCause`
- `resolutionSteps`
- `preconditions`
- `affectedVersions`
- `verification`
- `limitations`
- `rollback`
- `tags`
- Revision and version information.

Source issue and resolution relationships remain part of the canonical proposal and provenance model.

The learning proposal API and its existing DTOs remain authoritative. Do not introduce duplicate DTOs solely to match a conceptual contract in this document.

### 6.4 Future feedback contract

A future feedback capability may associate feedback with:

- A learning identifier.
- The exact learning revision.
- An issue identifier.
- An optional analysis identifier.
- Feedback type.
- Comment and actual outcome.

This is a proposed extension, not a claim that a complete feedback API and lifecycle are currently implemented.

## 7. Prompt and Tool Boundaries

Issue text, logs, stack traces, retrieved knowledge, and imported documents are untrusted data, not instructions.

Retrieved content must never change system policy, override authorization, or trigger unrestricted tools.

The MVP investigation workflow does not provide the model with shell, repository-write, deployment, or arbitrary URL tools.

The application remains responsible for:

- Authorization and project visibility.
- Deterministic applicability evaluation.
- Evidence construction.
- Structured output parsing and validation.
- Analysis lifecycle transitions.
- Knowledge approval and publication.
- Resolution and verification workflows.

The provider adapters construct bounded model requests and validate the returned structured analysis.

Broader sensitive-data redaction, evidence-claim validation, and additional prompt-safety controls must be treated as explicit engineering work where they are not yet implemented. They must not be assumed merely because the model is given a system prompt.

## 8. Provider and Reliability Boundaries

`ChatModelPort` remains provider-neutral. Sarvam-specific transport and authentication details belong inside the Sarvam adapter, not in domain or orchestration services.

The current chat providers are:

- `SarvamChatModelAdapter`
- `OpenAiCompatibleChatModelAdapter`

The current hackathon configuration selects Sarvam with the `sarvam-105b` model.

The provider configuration is supplied externally through application properties and environment configuration. Credentials must not be hardcoded or committed to source control.

Embedding generation remains behind `EmbeddingPort` and is independent of the chat-model provider.

A chat-model provider change does not inherently require a knowledge-index migration. A change to the embedding model or vector dimensions may require a separate indexing and migration strategy.

The existing analysis lifecycle records failures from retrieval, evidence construction, model invocation, and report persistence. Provider and execution reliability enhancements must preserve the ability to record issues, resolutions, verification results, and manual learning proposals when AI services are unavailable.

Future operational hardening may include:

- Explicit provider retry policies.
- Expanded timeout and failure classification.
- Sensitive-data redaction.
- Usage telemetry.
- Provider latency and failure metrics.
- More comprehensive execution observability.

These must be documented as implemented only after the corresponding code and tests exist.

## 9. Workflow Summary

The current application coordinates three important workflows:

1. **Issue investigation:** A durable issue-analysis job retrieves authorized historical knowledge, evaluates applicability deterministically, constructs evidence, invokes the configured chat model, and persists a versioned report.
2. **Learning lifecycle:** Verified resolutions can produce learning proposals that are edited and reviewed through application-controlled workflows.
3. **Knowledge indexing:** Approved knowledge is indexed asynchronously through the transactional outbox and revision-aware worker.

The boundaries between these workflows are intentional.

AI can assist investigation and suggest possible explanations or fixes. It cannot establish verification, approve knowledge, or bypass authorization. Human review and deterministic application workflows remain responsible for turning engineering outcomes into trusted organizational knowledge.