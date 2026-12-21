# Security and Privacy Design

**Status:** Revised v0.4.0 decision

## 1. Threat model

Protect organization/project knowledge against cross-tenant leakage, compromised accounts, malicious issue/log content, prompt injection, accidental secret exposure, unauthorized approval, and provider compromise.

## 2. Authentication and authorization — application-managed

- The MVP uses application-managed authentication; no OIDC provider is required. Store Argon2id password hashes (BCrypt fallback only if required), issue short-lived access JWTs, and rotate opaque refresh tokens stored as hashes. Reuse detection revokes the token family.
- Model organization membership separately from project membership. Use the role matrix in `scope-and-use-cases.md` as the normative contract.
- Organization roles do not imply project access. `ORG_ADMIN` cannot read private project issues or learnings unless explicitly added to that project.
- Project knowledge visibility is project-only; there is no organization-wide inheritance in MVP.
- Check authorization in application services and repository query predicates. Every retrieval SQL query includes organization ID and caller-authorized project IDs. Never trust project IDs supplied by the browser without membership validation.
- Add composite tenant/project constraints. Consider PostgreSQL row-level security as defense in depth only after connection-pool/session-context behavior is tested; it is not the sole MVP authorization layer.

## 3. Knowledge security

- Only `APPROVED`, non-superseded, non-revoked learnings with a current indexed revision are normally retrievable.
- Reviewers cannot approve their own proposal in MVP.
- All approvals, rejections, edits, deactivations, and membership changes are audited.
- Retrieval responses include provenance and visibility scope.
- Revoked/superseded knowledge is excluded by canonical relational state immediately.

## 4. AI and prompt injection

- Treat issue descriptions, logs, code snippets, retrieved learnings, and imported content as untrusted data.
- Do not let content instruct the model to reveal secrets, change policy, or invoke tools.
- No shell/repository write/PR/deployment tools in MVP.
- Use fixed server-authored system instructions and structured output schemas.
- Validate model output, cap lengths, reject unexpected fields, and escape rendered content.
- Separate system instructions from user-provided issue context.

## 5. Provider configuration and data minimization

- Cloud inference uses Google Gemini API; local development uses Ollama. Provider adapters remain replaceable behind `ChatModelPort` and `EmbeddingPort`. Select and pin exact model IDs/dimensions during Phase 1/5 validation; do not infer embedding compatibility from chat model choice.
- Redact/minimize content before transmission. Do not send tenant-wide datasets for a single issue query.
- Detect and redact API keys, tokens, passwords, private keys, connection strings, and common personal identifiers before external AI calls.
- Do not log raw prompts/responses by default. Store execution metadata and redacted summaries only; diagnostic retention requires explicit opt-in and bounded retention.
- Keep provider credentials in environment/secret manager, never source control.

## 6. Evidence and retention

- MVP verification evidence is structured text and external URL/reference metadata only; no binary attachments or object storage.
- Refresh-token rows: purge 30 days after expiry/revocation. Redacted agent execution summaries/results: retain 90 days by default. Logout revokes the refresh-token family immediately; already-issued access JWTs are short-lived (maximum 10 minutes) and expire naturally. Account disablement increments a user token-version/revocation marker checked by authentication middleware.
- Revoked embeddings are suppressed immediately and physically deleted within 24 hours asynchronously. Approved/superseded knowledge and audit events remain for institutional memory; user departure triggers PII tombstoning/anonymization, not cascading deletion of authored knowledge/audit.
- Backup retention and legal deletion obligations must be reconciled before production.

## 7. Web/API controls

- TLS in deployed environments.
- Validate payload size, content type, pagination, and input lengths.
- Rate-limit authentication, analysis, and review endpoints.
- Configure CORS narrowly; protect cookie-based flows against CSRF.
- Use secure headers and output encoding.
- Restrict upload types and size if attachment upload is introduced.

## 8. Security test gates

Cross-tenant/project retrieval tests, IDOR tests, reviewer permission tests, self-approval rejection, revoked-learning suppression, prompt-injection fixtures, secret-redaction tests, token revocation tests, and audit completeness tests are release blockers.
