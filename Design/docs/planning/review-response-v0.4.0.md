# Review Response — v0.4.0

**Status:** All five minor edge cases addressed; user-selected Phase 0 decisions recorded. Implementation remains blocked pending sign-off and technical validation.

## 1. Five edge-case corrections

| Finding | v0.4.0 resolution |
|---|---|
| Reviewer edit ownership | Reviewers cannot PATCH `PENDING_REVIEW` content. They use `request-changes`; proposer edits in `CHANGES_REQUESTED` and resubmits. |
| Reopened issue restoration | Persist `pre_analysis_status`; failed/cancelled analysis restores `OPEN` or `REOPENED` as appropriate. |
| Concurrent analysis | One non-terminal `ISSUE_ANALYSIS` execution per issue. Duplicate request returns `409 ANALYSIS_ALREADY_IN_PROGRESS` with existing execution ID. |
| Missing ER relation | Added `RESOLUTIONS` → `AGENT_EXECUTIONS` for `LEARNING_DRAFT` executions. |
| Nullable outbox key | `embedding_model_id` is `NOT NULL`; reserved `NONE` sentinel represents model-independent events such as `DEACTIVATE`. |
| Knowledge Center lifecycle override | `/projects/{projectId}/learnings` always enforces `APPROVED` and current `INDEXED` revision; no caller-controlled lifecycle/index status. |

## 2. Locked user decisions

- **Authentication:** application-managed; short-lived access JWTs, Argon2id password hashes (BCrypt fallback only if necessary), opaque refresh tokens hashed at rest and rotated on every refresh, reuse detection and family revocation. Logout revokes refresh family; access JWT maximum lifetime is 10 minutes.
- **Organization roles:** `ORG_OWNER`, `ORG_ADMIN`, `ORG_MEMBER`.
- **Project permissions:** base role `PROJECT_MAINTAINER`, `PROJECT_CONTRIBUTOR`, or `PROJECT_VIEWER`, plus independent `can_review` capability displayed as `PROJECT_REVIEWER`. Maintainer inherits contributor; viewer cannot review.
- **Least privilege:** `ORG_ADMIN` has no implicit access to private project issues or learnings; explicit project membership is required.
- **Knowledge scope:** project-only. No organization-wide inheritance or cross-project retrieval in MVP.
- **AI:** Google Gemini API for cloud LLM inference; Ollama for local development. Chat and embedding providers remain behind replaceable ports. Exact model IDs and embedding model/dimensions are validation items.
- **Database:** PostgreSQL 16 or 17 with pgvector >= 0.8.0; verify exact image/digest and iterative HNSW filtered scans in CI.
- **Evidence:** structured text and external reference metadata only; no binary uploads/object storage in MVP.
- **Retention:** refresh tokens purged 30 days after expiry/revocation; redacted agent execution summaries/results retained 90 days; revoked embeddings physically deleted asynchronously within 24 hours after immediate query suppression; audit events and approved/superseded learning retained subject to law/policy; user departure/deletion tombstones PII rather than cascading historical knowledge/audit.

## 3. Benchmark acceptance targets

- Zero cross-tenant/project leaks.
- Database-only retrieval p95 < 2 seconds at documented demo workload.
- Recall@5 >= 0.85 on held-out positive cases.
- Abstention precision >= 0.90 and false-positive applicability <= 0.05 on held-out negative cases.
- At least 60 synthetic cases, split by root-cause family to prevent near-duplicate leakage.

These are targets, not measured results.

## 4. Remaining validation before Phase 0 sign-off

1. Select exact Gemini and Ollama chat model IDs.
2. Select embedding provider/model and dimensions; benchmark filtered retrieval.
3. Pin and test exact PostgreSQL/pgvector image and Flyway migration.
4. Finalize invitation/email verification behavior for the demo.
5. Complete OpenAPI schemas, threat review, backup/restore and deletion policy validation.

Phase 0 remains open. No feature implementation is authorized by this revision alone.
