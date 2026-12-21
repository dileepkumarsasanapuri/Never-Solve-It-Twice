# API Specification — MVP Contract

**Status:** Proposed v0.4.0 contract. OpenAPI is the implementation source after Phase 0 approval.

Base path: `/api/v1`. JSON over HTTPS. UUID identifiers. Authenticated routes require a valid principal. Every project-scoped request is authorized server-side; inaccessible resources return `404` where disclosure would leak existence.

## 1. Authentication — application-managed (MVP decision)

The application owns registration/invitation eligibility, password verification, access-token issuance, refresh-token rotation, logout, and revocation. Use Argon2id for password hashes (BCrypt is an acceptable implementation fallback if Argon2id support is unavailable); never store plaintext credentials. Access tokens are short-lived signed JWTs. Refresh tokens are opaque high-entropy random values; store only a cryptographic hash, rotate on every refresh, and detect reuse by token family.

- `POST /auth/register` — create a user account; organization membership is granted only by organization invitation/owner action; `201`.
- `POST /auth/login` — authenticate credentials and return access token + refresh token; `200`.
- `POST /auth/refresh` — rotate the refresh token and issue a new access token and rotated refresh token; `200`; reuse/revoked/expired token returns `401` and revokes the family.
- `POST /auth/logout` — revoke current refresh-token family; `204`. Already-issued access JWTs remain valid only until their maximum 10-minute expiry; account disablement is enforced through a user token-version/revocation marker checked by authentication middleware.
- `GET /me` — caller profile and active memberships; `200`.

Email verification/invitation delivery may be stubbed in the hackathon demo, but membership activation must never be fabricated. Apply rate limits and generic login errors to prevent account enumeration. Refresh-token rows are retained for 30 days after expiry/revocation before purge.

## 2. Organizations, memberships, and projects

- `POST /organizations` — create organization; creator becomes `ORG_OWNER`; `201`.
- `GET /organizations` — list caller memberships; `200`.
- `GET /organizations/{organizationId}` — organization detail; `200`.
- `GET /organizations/{organizationId}/members` — list members; `200`.
- `POST /organizations/{organizationId}/members` — invite/add existing user by verified email and organization role; `201` (invitation lifecycle may be deferred if no email integration; membership activation must not be faked).
- `PATCH /organizations/{organizationId}/members/{userId}` — change organization role/status; `200`.
- `DELETE /organizations/{organizationId}/members/{userId}` — remove membership; `204`.
- `GET /organizations/{organizationId}/projects` — list visible projects; `200`.
- `POST /organizations/{organizationId}/projects` — create project under the path organization; `201`.
- `GET /projects/{projectId}` — project detail; `200`.
- `GET /projects/{projectId}/members` — list project members; `200`.
- `POST /projects/{projectId}/members` — add an existing organization member with base project role and optional `canReview` capability; `201`. `PROJECT_VIEWER` cannot receive `canReview=true`.
- `PATCH /projects/{projectId}/members/{userId}` — update base project role, `canReview`, or status; `200`.
- `DELETE /projects/{projectId}/members/{userId}` — remove project membership; `204`.

There is deliberately no root `POST /projects`; project creation is always nested under its organization to avoid ambiguous tenant context.

## 3. Issues, analysis, resolutions

- `POST /projects/{projectId}/issues` — create issue; `201`.
- `GET /projects/{projectId}/issues` — paginated issue list; filters include `status`, `createdBy`, `from`, `to`; `200`.
- `GET /issues/{issueId}` — authorized issue detail; `200`.
- `PATCH /issues/{issueId}` — edit permitted issue metadata using `If-Match`/`version`; `200`.
- `POST /issues/{issueId}/analysis` — enqueue analysis; `202` with `executionId`. Only `OPEN` or `REOPENED` issues may start analysis. At most one non-terminal `ISSUE_ANALYSIS` execution may exist per issue. A second request while one is `QUEUED` or `RUNNING` returns `409 ANALYSIS_ALREADY_IN_PROGRESS` with the existing `executionId`; callers may retry after it becomes terminal. Enforce with a partial unique index and transaction-safe insert.
- `POST /agent-executions/{executionId}/cancel` — request cancellation; `202` if cancellation is pending, `200` if already terminal; cancellation is cooperative and cannot undo completed side effects.
- `GET /agent-executions/{executionId}` — status/result; `200`.
- `POST /issues/{issueId}/resolutions` — record actual resolution; `201`.
- `GET /issues/{issueId}/resolutions` — list resolutions; `200`.
- `GET /resolutions/{resolutionId}` — resolution detail; `200`.
- `PATCH /resolutions/{resolutionId}` — edit resolution before it is used as an approved learning source; optimistic version required; `200`.
- `POST /resolutions/{resolutionId}/verification` — add verification record; `201`.

## 4. Learning proposal and knowledge lifecycle

A proposal and its resulting learning are **one aggregate and one UUID**, not separate independent records. `learning_proposals` is the canonical table name; approved records are addressed as `learnings` in the public API. The same ID is used before and after approval. A proposal becomes retrievable only after approval and successful current-revision indexing.

- `POST /resolutions/{resolutionId}/learning-proposals` — request a draft; `202` with `executionId` because extraction is asynchronous; the completed execution result includes the persisted `proposalId`. If AI is unavailable, a manual draft can be submitted via `POST /learning-proposals`.
- `POST /learning-proposals` — create a manual draft linked to a verified resolution; `201`.
- `GET /projects/{projectId}/learning-proposals?lifecycleStatus=&page=&size=` — reviewer queue; `200`.
- `GET /learning-proposals/{proposalId}` — proposal detail, revisions, review history, source resolution and provenance; `200`.
- `PATCH /learning-proposals/{proposalId}` — proposer edits only `DRAFT` or `CHANGES_REQUESTED`; `If-Match` required; `200`. A successful PATCH while in `CHANGES_REQUESTED` applies at least one content change and transitions the proposal to `DRAFT`, incrementing its content revision. A no-op PATCH is rejected. A reviewer cannot directly patch a `PENDING_REVIEW` proposal; the reviewer must use `request-changes`.
- `POST /learning-proposals/{proposalId}/submit` — accepts only `DRAFT`; submit/resubmit after validation transitions it to `PENDING_REVIEW`; `200`. Calling submit while the proposal is still `CHANGES_REQUESTED` is rejected (`409 INVALID_PROPOSAL_STATE`); the proposer must first PATCH the proposal, which moves it to `DRAFT`. Direct `CHANGES_REQUESTED` → `PENDING_REVIEW` is not allowed, even when the proposer intends to resubmit without changing content.
- `POST /learning-proposals/{proposalId}/approve` — approve edited proposal; `202` with `indexingStatus=PENDING`.
- `POST /learning-proposals/{proposalId}/reject` — reject with reason; `200`.
- `POST /learning-proposals/{proposalId}/request-changes` — return to proposer with required changes; `200`.
- `GET /projects/{projectId}/learnings?q=&component=&tag=&page=&size=` — authorized Knowledge Center search/list. `lifecycleStatus` is not a caller-controlled parameter: this endpoint hardcodes `APPROVED` and requires the current revision to be `INDEXED` and excludes revoked/superseded/stale revisions in SQL. `q` performs hybrid lexical/vector search; metadata filters are applied in SQL; `200`. Draft and review queues are available only through `/learning-proposals` to authorized proposers/reviewers.
- `GET /learnings/{learningId}` — detail, revision, source issue/resolution, verification, reviewer, applicability caveats, and index status; `200`.
- `POST /learnings/{learningId}/supersede` — link a replacement learning; body contains `replacementLearningId` and reason; `200`. The replacement must be an approved learning in the same organization and permitted scope. The old learning becomes `SUPERSEDED` and is immediately excluded from retrieval in the same transaction.
- `POST /learnings/{learningId}/deactivate` — revoke/suppress with reason; `200`.

## 5. Reuse feedback

- `POST /learnings/{learningId}/feedback` — record one developer's reuse outcome (body requires `issueId` and `feedbackType`); `201` on first insert, `200` when updating the caller's existing feedback (idempotent on `(learning_id, issue_id, user_id)`).
- `GET /issues/{issueId}/learning-feedback` — list feedback for authorized issue participants/reviewers; `200`.

Feedback types: `HELPFUL`, `NOT_HELPFUL`, `NOT_APPLICABLE`, `OUTDATED`, `NOT_TRIED`. Optional fields: `analysisExecutionId`, `comment`, `actualOutcome`. Feedback is evidence for quality metrics, not automatic proof that the underlying learning is correct. Avoid duplicate counting; one actor can update their feedback for the same issue/learning pair.

## 6. Audit

- `GET /organizations/{organizationId}/audit-events?actorId=&action=&targetType=&from=&to=&page=&size=` — paginated audit history; `ORG_OWNER`/`ORG_ADMIN` or explicit `AUDIT_READ` capability only; `200`.
- `GET /projects/{projectId}/audit-events?...` — project-scoped audit history for authorized audit readers; `200`.

Audit payloads are redacted metadata, not raw prompts, secrets, or complete log bodies.

## 7. Common contracts

- Optimistic concurrency: mutable resources expose `version`; mutations accept `If-Match` (or explicit `expectedVersion`) and return `409 VERSION_CONFLICT` on stale writes.
- Pagination: `page` zero-based, `size` capped (default 20, max 100), response includes `items`, `page`, `size`, `totalElements`, `totalPages`.
- Common errors: `400` invalid request; `401` unauthenticated; `403` unauthorized capability; `404` absent/concealed resource; `409` version/state conflict; `422` invalid domain transition; `429` rate limit; `500` unexpected failure; `503` required dependency unavailable.
- Error body: `code`, `message`, `correlationId`, optional `fieldErrors`, and optional safe `details`. `ANALYSIS_ALREADY_IN_PROGRESS` includes `details.existingExecutionId`.
- Long-running workflows return `202` and a durable ID. Clients poll initially; SSE is deferred. `POST /agent-executions/{executionId}/cancel` requests cooperative cancellation.
- Never expose stack traces, SQL, provider secrets, raw prompts, or unredacted issue content.

## 8. Analysis result shape (illustrative)

```json
{
  "executionId": "uuid",
  "status": "COMPLETED",
  "retrieval": {
    "status": "MEMORY_UNAVAILABLE",
    "candidates": [],
    "message": "Knowledge search was unavailable; this is not a no-match result"
  },
  "debugging": {
    "status": "COMPLETED",
    "hypotheses": [],
    "disclaimer": "AI-generated hypotheses are not verified fixes."
  }
}
```

Actual OpenAPI schemas must define role enums, transition preconditions, field-level authorization, idempotency keys, request size limits, and all response DTOs before implementation.
