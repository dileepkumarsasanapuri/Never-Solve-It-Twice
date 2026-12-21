# Reliability, Failure Handling, State Machines, and Observability

**Status:** Canonical state contract v0.4.0. The enum names in this document are normative for API, database, tests, and UI.

## 1. Failure principles

- Distinguish `NO_MATCH` from `MEMORY_UNAVAILABLE`.
- Preserve approved canonical learning if an embedding or chat provider is unavailable.
- Persist durable workflow state before acknowledging asynchronous work.
- Retries are bounded, observable, and idempotent.
- Never silently discard outbox events or stale executions.
- Terminal states are immutable except through explicit compensating domain actions.

## 2. Canonical enums and transitions

### Issue

Statuses: `OPEN`, `ANALYSIS_QUEUED`, `ANALYZING`, `RESOLVED`, `CLOSED`, `REOPENED`.

Allowed transitions:
- create → `OPEN`
- `OPEN` → `ANALYSIS_QUEUED`, `RESOLVED`, `CLOSED`
- `ANALYSIS_QUEUED` → `ANALYZING`, or restore the recorded `pre_analysis_status` (`OPEN` or `REOPENED`) on enqueue failure/cancel.
- `ANALYZING` → the recorded `pre_analysis_status` (`OPEN` or `REOPENED`) when analysis ends without a verified resolution; `RESOLVED` only when an actual verified resolution is recorded; `CLOSED` only by an authorized close action. Analysis completion itself never changes an issue to `RESOLVED`.
- `RESOLVED` → `CLOSED`, `REOPENED`
- `CLOSED` → `REOPENED`
- `REOPENED` → `OPEN`, `ANALYSIS_QUEUED`, `RESOLVED`. If analysis is started from `REOPENED`, persist `pre_analysis_status=REOPENED`; cancellation/failure/completion without a verified fix restores `REOPENED`, not `OPEN`.

AI analysis completion does not itself resolve or close an issue.

### Resolution

Statuses: `RECORDED`, `PENDING_VERIFICATION`, `VERIFIED`, `VERIFICATION_FAILED`, `WITHDRAWN`.

Allowed transitions:
- create → `RECORDED` (or `PENDING_VERIFICATION` when verification is initiated immediately)
- `RECORDED` → `PENDING_VERIFICATION`, `WITHDRAWN`
- `PENDING_VERIFICATION` → `VERIFIED`, `VERIFICATION_FAILED`, `WITHDRAWN`
- `VERIFICATION_FAILED` → `PENDING_VERIFICATION`, `WITHDRAWN`
- `VERIFIED` → `WITHDRAWN` only through an audited correction/revocation action; prior verification evidence remains immutable
- `WITHDRAWN` is terminal

Only `VERIFIED` resolutions can source a learning proposal. A verification record is append-only; correction creates a new record rather than overwriting evidence.

### Learning lifecycle

Statuses: `DRAFT`, `PENDING_REVIEW`, `CHANGES_REQUESTED`, `REJECTED`, `APPROVED`, `SUPERSEDED`, `REVOKED`.

Allowed transitions:
- create → `DRAFT`
- `DRAFT` → `PENDING_REVIEW`
- `PENDING_REVIEW` → `APPROVED`, `CHANGES_REQUESTED`, `REJECTED`. Reviewers never directly edit proposal content while it is pending review; they request changes with comments. The proposer then edits after transition to `CHANGES_REQUESTED` and resubmits.
- `CHANGES_REQUESTED` → `DRAFT` only through a proposer `PATCH` that changes at least one content field; the PATCH increments the content revision. A no-op PATCH is rejected. The proposer then calls `POST /learning-proposals/{proposalId}/submit` from `DRAFT` to transition to `PENDING_REVIEW`. Submit directly from `CHANGES_REQUESTED` is rejected (`409 INVALID_PROPOSAL_STATE`); there is no direct `CHANGES_REQUESTED` → `PENDING_REVIEW` transition.
- `APPROVED` → `SUPERSEDED`, `REVOKED`
- `REJECTED` is terminal for that proposal; a materially new attempt creates a new proposal linked to the same verified source
- `SUPERSEDED` and `REVOKED` are terminal

`ACTIVE` is **not** a lifecycle enum. Retrieval eligibility is derived: lifecycle `APPROVED`, not superseded/revoked, current content revision indexed, and scope authorized. Reviewer must differ from proposer.

### Indexing projection

Statuses: `PENDING`, `PROCESSING`, `INDEXED`, `RETRYING`, `FAILED`, `STALE`.

Transitions: `PENDING` → `PROCESSING`; `PROCESSING` → `INDEXED` or `RETRYING` or `FAILED`; `RETRYING` → `PROCESSING` or `FAILED`; `INDEXED` → `STALE` when learning revision/model changes or content is deactivated; `FAILED` → `RETRYING` by retry/replay; `STALE` → `PENDING` for reindex. Indexing state never changes learning lifecycle.

### Analysis execution

Statuses: `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`, `TIMED_OUT`.

Transitions: `QUEUED` → `RUNNING` or `CANCELLED`; `RUNNING` → `COMPLETED`, `FAILED`, `CANCELLED`, `TIMED_OUT`; terminal states do not transition. Cancellation request sets `cancellation_requested_at`; worker checks at safe stage boundaries and records `CANCELLED`. If completion wins the race, return `COMPLETED` and record that cancellation arrived too late.

### Retrieval result

Statuses: `SUCCESS`, `NO_MATCH`, `INSUFFICIENT_EVIDENCE`, `MEMORY_UNAVAILABLE`. These describe a retrieval attempt, not a durable learning lifecycle.

### Analysis concurrency invariant

At most one non-terminal `ISSUE_ANALYSIS` execution (`QUEUED` or `RUNNING`) may exist for an issue. A concurrent duplicate request returns `409 ANALYSIS_ALREADY_IN_PROGRESS` and the existing execution ID; it does not create a second execution. Enforce this with a PostgreSQL partial unique index over `issue_id` for `execution_type='ISSUE_ANALYSIS' AND status IN ('QUEUED','RUNNING')`, plus transactional conflict handling. After a terminal state, a new analysis may be requested.

## 3. Execution lease and stale RUNNING recovery

Every claimed `agent_execution` has `lease_owner`, `lease_expires_at`, `heartbeat_at`, `attempt`, and `version`. Workers renew leases while active. A recovery scheduler scans expired `RUNNING` leases using `FOR UPDATE SKIP LOCKED`; it either requeues a retryable execution (`QUEUED`, increment attempt) or marks it `TIMED_OUT`/`FAILED` according to deadline and retry policy. Recovery is idempotent and emits audit/metrics. A worker whose lease was lost must not commit a result; verify lease ownership/version before finalization. User cancellation is persisted and observed at checkpoints.

## 4. Outbox and indexing worker

Approval and outbox insertion occur in one PostgreSQL transaction. Worker claims events with `FOR UPDATE SKIP LOCKED`, sets lease owner/expiry, and processes outside the claim transaction. On success, projection upsert and event completion are committed safely. On crash/lease expiry, another worker reclaims the event. Idempotency key is `(aggregate_id, aggregate_revision, embedding_model_id, event_type)`. `embedding_model_id` is always non-null: embedding events carry the concrete model identifier; model-independent events such as `DEACTIVATE` use the reserved sentinel `NONE`. Enforce a normal `UNIQUE` constraint and reject the sentinel as a real provider/model identifier. This avoids PostgreSQL NULL-distinct uniqueness behavior. Reconciliation detects approved current revisions without a current index.

## 5. Retry policy

Use exponential backoff with jitter and maximum attempt/age. Separate transient network/rate-limit/server errors from permanent validation/authentication/model-dimension errors. Permanent failures require operator visibility and manual replay. Avoid retry storms; apply provider circuit breakers and bounded concurrency.

## 6. Degraded modes

- Embedding provider unavailable during indexing: learning remains `APPROVED`; projection remains `PENDING`/`RETRYING`/`FAILED`; retry later.
- Embedding provider unavailable during query: return `MEMORY_UNAVAILABLE`, not `NO_MATCH`. If lexical-only fallback is configured, return partial/degraded metadata explicitly.
- Chat provider unavailable: retrieval may still succeed; debugging or AI-assisted draft generation reports provider unavailable and allows manual draft entry.
- PostgreSQL unavailable: core workflow cannot safely proceed; return `503`.
- Stale index revision: exclude it; do not serve stale content as current.

## 7. Observability

Structured logs include correlation ID, execution ID, tenant-safe identifiers, module, duration, and error category. Metrics: retrieval latency/precision, candidate counts, reuse feedback outcomes, embedding/LLM latency and usage, outbox backlog/age, indexing lag/failure, stale execution count, timeout rate, and authorization denials. Never log secrets, auth headers, or unredacted prompts. Use Actuator readiness/health; tracing can be added when deployment warrants it.
