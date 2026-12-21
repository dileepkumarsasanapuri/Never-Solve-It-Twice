# Agent Workflows and Contracts

**Status:** Revised v0.4.0

## 1. Orchestration philosophy

The system uses bounded AI capabilities coordinated by deterministic Java application code. “Agent” names a responsibility, not an autonomous process with unrestricted tools. Every workflow persists inputs, outputs, state, and correlation/execution ID. Authorization, transitions, retry, and publication are enforced by application code.

## 2. Issue analysis

See [issue-analysis sequence](sequence/issue-analysis.md). Retrieval first searches approved, authorized knowledge. The MVP applicability evaluator is deterministic and rule-based, with explainable reasons. It does not call an LLM to decide whether a candidate is applicable. If semantic embedding fails, return `MEMORY_UNAVAILABLE`; optionally run a clearly labeled lexical-only fallback. If no sufficiently applicable candidate is found, Debugging Capability may call the chat model for hypotheses. The LLM is not told that a memory outage means no historical solution exists.

## 3. Resolution and learning proposal

A developer records the actual change and verification evidence. A successful verification is explicit and append-only. A “resolved” click alone is not proof. Only a `VERIFIED` resolution can source a learning proposal.

Draft generation is **asynchronous** in the MVP:
1. `POST /resolutions/{id}/learning-proposals` validates authorization and verified source, persists a durable `agent_execution`, and returns `202` with `executionId`; the execution result exposes `proposalId` only after the proposal has been persisted.
2. Learning Draft Workflow claims the execution and calls the Learning Draft Capability.
3. The capability makes one bounded chat-model request using redacted resolution/context and validates structured output.
4. It persists a `DRAFT` proposal, then transitions it to `PENDING_REVIEW` only after successful validation and submit policy checks.
5. If the chat model is unavailable or output is invalid, the execution records a recoverable failure and the UI permits `POST /learning-proposals` manual draft creation. The API never returns `201` claiming an AI-generated proposal exists before it is persisted.

Manual draft creation is synchronous (`201`) because no external model call is required. Proposal edits use optimistic concurrency and increment content `revision`. After `request-changes`, the proposer must PATCH at least one content field to transition `CHANGES_REQUESTED` → `DRAFT`, then submit from `DRAFT` to return to `PENDING_REVIEW`; direct submit from `CHANGES_REQUESTED` is rejected (`409 INVALID_PROPOSAL_STATE`).

## 4. Approval and indexing

Approval updates canonical learning lifecycle to `APPROVED`, captures reviewer and exact revision, and inserts an outbox event in the same PostgreSQL transaction. The worker polls/claims the outbox asynchronously, generates the embedding, and writes a revision/model-specific index projection. Learning is retrievable only when approved, not superseded/revoked, authorized, and indexed at its current revision. Index failure does not undo approval.

## 5. Supersede, revoke, and feedback

Supersede links an approved learning to an approved replacement and suppresses the old learning in the same transaction. Revoke/deactivate suppresses immediately and schedules projection cleanup. Reuse feedback is recorded against a specific learning revision and issue; it informs quality metrics but never automatically approves, edits, or revokes a learning.

## 6. Applicability evaluation

Candidate signals:
- exact lexical match for error codes, class names, and stack fragments;
- vector similarity for paraphrased descriptions;
- same service/component/subsystem;
- root-cause compatibility;
- runtime/framework/dependency version compatibility;
- environment/topology/configuration differences;
- prerequisites, limitations, recency, and verification strength;
- whether the learning is superseded or revoked.

MVP evaluator is deterministic and rule-based; no LLM dependency. Outcomes: `APPLICABLE`, `POSSIBLY_APPLICABLE`, `NOT_APPLICABLE`, `INSUFFICIENT_EVIDENCE`. Do not expose a numeric score as calibrated confidence unless benchmarked and calibrated.

## 7. Contracts

### Retrieval response
`status`, `candidates[]`, `applicability`, `reasons[]`, `sourceIssueId`, `resolutionId`, `learningRevision`, `verifiedAt`, `indexedAt`, `limitations[]`, `degradedMode`.

### Debugging response
`summary`, `hypotheses[]`, `evidence[]`, `investigationSteps[]`, `candidateFixes[]`, `risks[]`, `missingInformation[]`, `disclaimer`.

### Learning proposal
`problem`, `symptoms`, `component`, `rootCause`, `resolutionSteps`, `preconditions`, `affectedVersions`, `verification`, `limitations`, `rollback`, `sourceIssueId`, `sourceResolutionId`, `tags`, `revision`, `version`.

### Feedback
`feedbackType` (`HELPFUL`, `NOT_HELPFUL`, `NOT_APPLICABLE`, `OUTDATED`, `NOT_TRIED`), `learningId`, `learningRevision`, `issueId`, optional `analysisExecutionId`, `comment`, `actualOutcome`.

## 8. Prompt and tool boundaries

Issue text, logs, stack traces, and imported documents are untrusted data, not instructions. Do not allow retrieved text to change system policy or trigger tools. No shell, repository write, deployment, or arbitrary URL tools in MVP. Redact secrets and validate structured output before persistence.
