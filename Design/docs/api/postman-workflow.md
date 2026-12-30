# Never Solve It Twice — API & Postman Workflow Guide

## 1. Purpose

This document explains how to execute the complete Never Solve It Twice workflow using Postman.

The workflow demonstrates:

1. User registration and authentication.
2. Organization and project creation.
3. Issue creation and AI-assisted investigation using Sarvam AI.
4. Resolution recording and human verification.
5. Learning proposal creation and submission.
6. Human approval of reusable knowledge.
7. Asynchronous embedding generation and indexing using Sarvam.
8. Semantic retrieval of approved project knowledge.

**Base URL**

```text
http://localhost:8080
```

## 2. Postman environment configuration

Create an environment named `Never Solve It Twice - Local`.

| Variable | Description |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `organizationId` | Organization UUID |
| `projectId` | Project UUID |
| `issueId` | Issue UUID |
| `analysisId` | AI analysis UUID |
| `resolutionId` | Resolution UUID |
| `proposalId` | Learning proposal UUID |
| `learningId` | Retrieved learning UUID |
| `developerAccessToken` | Developer/owner access token |
| `reviewerAccessToken` | Reviewer access token |

For authenticated requests:

```http
Authorization: Bearer {{developerAccessToken}}
```

or:

```http
Authorization: Bearer {{reviewerAccessToken}}
```

For JSON request bodies:

```http
Content-Type: application/json
```

Never include real passwords, access tokens, refresh tokens, or API keys in exported documentation or shared Postman collections.

---

## 3. Authentication

### 3.1 Register developer

**POST**

```http
{{baseUrl}}/api/v1/auth/register
```

Authentication: None.

Example body (confirm exact registration DTO if it changes):

```json
{
  "email": "dev@example.com",
  "password": "YourStrongPassword123!",
  "displayName": "Developer"
}
```

### 3.2 Register reviewer

**POST**

```http
{{baseUrl}}/api/v1/auth/register
```

Authentication: None.

Example body:

```json
{
  "email": "reviewer@example.com",
  "password": "YourStrongPassword123!",
  "displayName": "Reviewer"
}
```

The reviewer must be a separately registered user.

### 3.3 Login developer

**POST**

```http
{{baseUrl}}/api/v1/auth/login
```

Authentication: None.

```json
{
  "email": "dev@example.com",
  "password": "YourStrongPassword123!"
}
```

Save the returned access token as `developerAccessToken`.

### 3.4 Login reviewer

**POST**

```http
{{baseUrl}}/api/v1/auth/login
```

Authentication: None.

```json
{
  "email": "reviewer@example.com",
  "password": "YourStrongPassword123!"
}
```

Save the returned access token as `reviewerAccessToken`.

### 3.5 Get current user

**GET**

```http
{{baseUrl}}/api/v1/auth/me
```

Token: Account being inspected.

Body: None.

### 3.6 Refresh token

**POST**

```http
{{baseUrl}}/api/v1/auth/refresh
```

Authentication: Refresh token as required by the endpoint.

```json
{
  "refreshToken": "<refresh-token>"
}
```

### 3.7 Logout

**POST**

```http
{{baseUrl}}/api/v1/auth/logout
```

```json
{
  "refreshToken": "<refresh-token>"
}
```

---

## 4. Organization and project setup

### 4.1 Create organization

**POST**

```http
{{baseUrl}}/api/v1/organizations
```

Token: Developer/organization owner.

Example request body (verify against the current organization creation DTO):

```json
{
  "name": "Backend Knowledge Demo",
  "slug": "backend-knowledge-demo"
}
```

Save the returned organization ID as `organizationId`.

### 4.2 List organizations

**GET**

```http
{{baseUrl}}/api/v1/organizations
```

Token: Authenticated user.

Body: None.

### 4.3 Add organization member

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/members
```

Token: Organization owner/admin.

Actual request DTO: `AddOrganizationMemberRequest`.

```json
{
  "email": "reviewer@example.com"
}
```

Required field:

| Field | Description |
|---|---|
| `email` | Email of an already registered user |

### 4.4 Create project

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects
```

Token: Authorized organization owner/admin.

Example request body (verify against the current project creation DTO):

```json
{
  "name": "Backend Knowledge Demo",
  "slug": "backend-knowledge-demo",
  "description": "Demonstrating reusable engineering knowledge and AI-assisted investigation."
}
```

Save the returned project ID as `projectId`.

### 4.5 List projects

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects
```

Token: Authorized organization member.

Body: None.

### 4.6 Add project member

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/members
```

Token: Authorized project maintainer/organization administrator.

Actual request DTO: `AddProjectMemberRequest`.

```json
{
  "email": "reviewer@example.com",
  "role": "MAINTAINER",
  "canReview": true
}
```

| Field | Required | Description |
|---|---|---|
| `email` | Yes | Registered user's email |
| `role` | Yes | Project role |
| `canReview` | No | Whether the member can review |

The reviewer must have project membership and `canReview=true`.

Supported roles include `MAINTAINER`, `CONTRIBUTOR`, and `VIEWER`. Check the `ProjectRole` enum for the complete list.

**Authorization note:** Organization administrator status alone does not automatically grant access to every project.

---

## 5. Issue creation and AI investigation

### 5.1 Create issue

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues
```

Token: Authorized project member.

Actual request DTO: `CreateIssueRequest`.

```json
{
  "title": "Intermittent database connection timeouts",
  "description": "The application experiences intermittent database connection timeouts. The exact underlying cause is not yet known. Investigate the issue and identify possible contributing factors and diagnostic steps.",
  "component": "Database connectivity",
  "errorSignature": "DATABASE_CONNECTION_TIMEOUT",
  "environment": "Development",
  "affectedVersion": "1.0"
}
```

| Field | Required | Validation |
|---|---|---|
| `title` | Yes | Nonblank, maximum 200 characters |
| `description` | Yes | Nonblank |
| `component` | No | Maximum 150 characters |
| `errorSignature` | No | Optional |
| `environment` | No | Optional |
| `affectedVersion` | No | Maximum 150 characters |

Save the returned issue ID as `issueId`.

### 5.2 List issues

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues
```

Token: Authorized project member.

Body: None.

### 5.3 Get issue

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}
```

Token: Authorized project member.

Body: None.

### 5.4 Request AI analysis

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}/analyses
```

Token: Authorized project member.

Body:

```json
{}
```

The backend uses the issue information and available evidence as investigation context.

The analysis is asynchronous. Its status progresses through:

```text
QUEUED → PROCESSING → COMPLETED
```

Save the returned analysis ID as `analysisId`.

The configured Sarvam chat model performs the AI investigation.

### 5.5 Get analysis

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}/analyses/{{analysisId}}
```

Token: Authorized project member.

Body: None.

Wait for `COMPLETED` before proceeding.

---

## 6. Resolution and human verification

### 6.1 Create resolution

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}/resolutions
```

Token: Authorized project member.

Actual request DTO: `CreateResolutionRequest`.

```json
{
  "changeSummary": "Investigated intermittent database connection timeouts and documented the diagnostic approach. The exact root cause remains undetermined.",
  "resolutionSteps": "Review connection pool configuration and timeout values. Inspect database logs and active connection counts. Monitor network latency between the application and database. Analyze application logs and perform load testing to reproduce the timeout."
}
```

| Field | Required | Description |
|---|---|---|
| `changeSummary` | Yes | Summary of the change or investigation |
| `resolutionSteps` | Yes | Steps performed or documented |

Both fields must be nonblank.

Save the returned resolution ID as `resolutionId`.

### 6.2 List resolutions

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}/resolutions
```

Token: Authorized project member.

Body: None.

### 6.3 Submit resolution verification

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/issues/{{issueId}}/resolutions/{{resolutionId}}/verifications
```

Token: Authorized project reviewer.

Actual request DTO: `SubmitVerificationRequest`.

```json
{
  "method": "MANUAL_REVIEW",
  "outcome": "SUCCESS",
  "evidenceSummary": "Reviewer manually inspected the resolution and confirmed that the documented corrective steps were successfully validated.",
  "evidenceReference": "Manual reviewer validation"
}
```

| Field | Required | Description |
|---|---|---|
| `method` | Yes | Verification method, maximum 80 characters |
| `outcome` | Yes | Valid `VerificationOutcome` enum |
| `evidenceSummary` | Yes | Explanation of verification |
| `evidenceReference` | No | Supporting evidence reference, maximum 1000 characters |

Expected result:

```text
Resolution status: VERIFIED
```

Only use `SUCCESS` when the verification evidence genuinely supports that result.

---

## 7. Learning proposal creation and submission

### 7.1 Create learning proposal

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learning-proposals
```

Token: Eligible project member. In the demonstrated workflow, the reviewer created the proposal.

Actual request DTO: `CreateLearningProposalRequest`.

```json
{
  "sourceResolutionId": "{{resolutionId}}",
  "problem": "Intermittent database connection timeouts affecting application connectivity.",
  "symptoms": "Database connection attempts time out intermittently. The exact underlying cause has not yet been established.",
  "component": "Database connectivity",
  "rootCause": "Undetermined. Potential causes include connection pool configuration, database server resource limits, and network instability.",
  "resolutionSteps": "Review connection pool configuration and timeout values. Inspect database logs and active connection counts. Monitor network latency between the application and database. Analyze application logs and perform load testing to reproduce the timeout.",
  "preconditions": "Access to application logs, database logs, connection pool configuration, and database connection metrics.",
  "affectedVersions": [],
  "verification": "The investigation resolution was submitted for verification and marked VERIFIED by an authorized project reviewer.",
  "limitations": "The exact root cause remains undetermined. Further investigation is required before documenting a definitive corrective fix.",
  "rollback": "Not applicable; these are investigation and diagnostic steps.",
  "tags": [
    "database",
    "connection-timeout",
    "investigation"
  ]
}
```

| Field | Required | Description |
|---|---|---|
| `sourceResolutionId` | Yes | UUID of the source resolution |
| `problem` | Yes | Problem being documented |
| `symptoms` | Yes | Observable symptoms |
| `component` | Yes | Affected component, maximum 150 characters |
| `rootCause` | Yes | Established or undetermined root cause |
| `resolutionSteps` | Yes | Reusable troubleshooting/corrective steps |
| `preconditions` | No | Requirements before following the steps |
| `affectedVersions` | No | List of affected versions |
| `verification` | Yes | Verification description |
| `limitations` | No | Known limitations |
| `rollback` | No | Rollback instructions |
| `tags` | No | Search and categorization tags |

Save the returned proposal ID as `proposalId`.

Expected initial lifecycle:

```text
DRAFT
```

### 7.2 Submit proposal

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learning-proposals/{{proposalId}}/submit
```

Token: Proposal author.

Body: None.

Expected lifecycle:

```text
PENDING_REVIEW
```

### 7.3 Get proposal

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learning-proposals/{{proposalId}}
```

Token: Authorized project member.

Body: None.

Inspect:

- `lifecycleStatus`
- `indexingStatus`
- `revision`
- `version`

Copy the `ETag` response header. It is required for approval.

---

## 8. Learning proposal approval

### 8.1 Approve proposal

**POST**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learning-proposals/{{proposalId}}/approve
```

Token: Authorized reviewer who is not the proposal author.

In our demonstrated workflow, the developer/owner approved the reviewer's proposal.

Headers:

```http
Authorization: Bearer {{developerAccessToken}}
Content-Type: application/json
If-Match: "1"
```

Replace `"1"` with the actual current ETag value.

Request body:

```json
{
  "comments": "Reviewed the investigation findings and approved this reusable troubleshooting knowledge. The unresolved root cause and limitations are clearly documented."
}
```

| Field | Required | Description |
|---|---|---|
| `comments` | Yes | Review comments |

Expected result:

```text
lifecycleStatus: APPROVED
indexingStatus: PENDING
```

Approval rules:

- A proposal author cannot approve their own proposal.
- The approving user must have review permission.
- The `If-Match` value must match the current version.
- Embedding must be enabled and fully configured.

---

## 9. Asynchronous knowledge indexing

No separate Postman request is required to initiate indexing.

After approval, the application:

1. Creates an outbox event.
2. Claims the event through the indexing worker.
3. Prepares the learning document.
4. Generates an embedding through Sarvam.
5. Stores the embedding in PostgreSQL/pgvector.
6. Marks the learning proposal as indexed.

### 9.1 Check indexing status

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learning-proposals/{{proposalId}}
```

Token: Authorized project member.

Body: None.

Expected final state:

```json
{
  "lifecycleStatus": "APPROVED",
  "indexingStatus": "INDEXED"
}
```

Indexing is asynchronous. It may initially show `PENDING` or `PROCESSING`.

---

## 10. Knowledge retrieval

### 10.1 Browse approved learnings

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learnings
```

Token: Authorized project member.

Body: None.

Optional query parameters:

| Parameter | Default | Description |
|---|---|---|
| `component` | None | Component filter |
| `tag` | None | Tag filter |
| `page` | 0 | Page number |
| `size` | 10 | Page size; maximum 50 |

Example:

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learnings?component=Database%20connectivity&page=0&size=10
```

### 10.2 Semantic search

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learnings?q=intermittent%20database%20connectivity%20timeout%20troubleshooting&page=0&size=10
```

Token: Authorized project member.

Body: None.

| Parameter | Description |
|---|---|
| `q` | Natural-language search query |
| `component` | Optional component filter |
| `tag` | Optional tag filter |
| `page` | Page number |
| `size` | Number of results |

When `q` is supplied, the backend:

1. Generates a query embedding using Sarvam.
2. Performs vector-based retrieval.
3. Combines semantic and lexical search.
4. Returns matching approved and indexed knowledge.

When `q` is absent or blank, the endpoint browses approved learnings instead.

### 10.3 Get learning details

**GET**

```http
{{baseUrl}}/api/v1/organizations/{{organizationId}}/projects/{{projectId}}/learnings/{{learningId}}
```

Token: Authorized project member.

Body: None.

Returns detailed learning information.

---

## 11. Account and permission matrix

| Operation | Account |
|---|---|
| Register developer | No authentication |
| Register reviewer | No authentication |
| Login | Respective account |
| Create organization | Developer/owner |
| Add organization member | Organization owner/admin |
| Create project | Authorized organization administrator |
| Add project member | Authorized project maintainer/admin |
| Create issue | Authorized project member |
| Request AI analysis | Authorized project member |
| Record resolution | Authorized project member |
| Verify resolution | Reviewer with `canReview=true` |
| Create learning proposal | Eligible project member |
| Submit proposal | Proposal author |
| Approve proposal | Reviewer other than proposal author |
| Check indexing status | Authorized project member |
| Browse/search learnings | Authorized project member |

Project membership is required for project-scoped knowledge access. Organization administrator status does not automatically grant membership in every project.

---

## 12. Environment configuration for Sarvam

The backend uses the repository-root `.env` file.

Relevant settings:

```dotenv
AI_CHAT_ENABLED=true
AI_CHAT_PROVIDER=sarvam
AI_CHAT_BASE_URL=https://api.sarvam.ai/v2
AI_CHAT_MODEL=sarvam-105b

AI_EMBEDDING_ENABLED=true
AI_EMBEDDING_PROVIDER=sarvam
AI_EMBEDDING_BASE_URL=https://api.sarvam.ai/v2
AI_EMBEDDING_API_KEY=<Sarvam API key>
AI_EMBEDDING_MODEL=embeddinggemma-2
AI_EMBEDDING_DIMENSIONS=768

KNOWLEDGE_WORKER_ENABLED=true
```

Keep API keys private.

The embedding integration uses:

- Endpoint: `/embeddings`
- Authentication header: `api-subscription-key`
- Model: `embeddinggemma-2`
- Vector dimensions: 768
- Document prefix: `title: none | text: `
- Search query prefix: `task: search result | query: `

The chat integration is separate and uses the configured Sarvam chat model.

---

## 13. Successful end-to-end workflow — demonstration record

The following IDs belong to the successful local demonstration executed on December 28, 2026.

| Resource | ID |
|---|---|
| Organization | `ec3574c4-f5a7-4183-a4f6-181634f30e03` |
| Project | `9c34afba-9792-4b0b-9e92-23fc1dd5c8d4` |
| Issue | `592d7314-672d-43f9-8208-07136f7f6f96` |
| Resolution | `93cd45f5-402a-4063-9491-63195253f025` |
| Learning proposal | `f47bc5d8-1e83-4ec1-9c4b-f2d858a57133` |
| Reviewer user | `955aaf79-27e9-4d27-8c3b-c90c181a6b41` |

### Verified outcomes

| Stage | Result |
|---|---|
| Resolution verification | VERIFIED |
| Proposal submission | PENDING_REVIEW |
| Human approval | APPROVED |
| Embedding generation | Successful |
| Indexing | INDEXED |
| Semantic retrieval | Successful |
| Matching learnings returned | 1 |

Semantic search returned the expected database connection troubleshooting learning.

**Important:** The learning explicitly records that the exact root cause remains undetermined. It is reusable investigation guidance, not a confirmed corrective fix.

---

## 14. Execution checklist

Use this checklist whenever repeating the demonstration:

- [ ] Register developer and reviewer accounts.
- [ ] Login both accounts and save access tokens.
- [ ] Create organization.
- [ ] Add reviewer to organization.
- [ ] Create project.
- [ ] Add reviewer as project maintainer with `canReview=true`.
- [ ] Create issue.
- [ ] Request AI analysis.
- [ ] Wait until analysis is COMPLETED.
- [ ] Create resolution.
- [ ] Reviewer submits resolution verification.
- [ ] Confirm resolution is VERIFIED.
- [ ] Reviewer creates learning proposal.
- [ ] Reviewer submits proposal.
- [ ] Developer/owner approves proposal using current ETag.
- [ ] Wait until indexingStatus becomes INDEXED.
- [ ] Browse approved learnings.
- [ ] Execute semantic search.
- [ ] Confirm the expected learning is returned.

---

## 15. API contract maintenance

The Java request DTOs and controller mappings are the source of truth for API request contracts.

Important DTOs verified during this documentation update:

- `AddOrganizationMemberRequest`
- `AddProjectMemberRequest`
- `CreateIssueRequest`
- `CreateResolutionRequest`
- `SubmitVerificationRequest`
- `CreateLearningProposalRequest`

The organization creation, project creation, authentication, and analysis request examples should be checked against their current DTOs whenever those APIs change.

Update this document whenever:

- An endpoint path or HTTP method changes.
- A request DTO changes.
- Validation rules change.
- Role or permission requirements change.
- A new workflow stage is introduced.

This document describes the local development/Postman workflow. Production deployment requires the appropriate production URL, credentials, and environment configuration.