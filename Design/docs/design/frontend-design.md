# Frontend Design

| Attribute | Value |
|---|---|
| Product | Never Solve It Twice |
| Document | Frontend Design |
| Version | 0.1.0 |
| Status | Proposed |
| Last Updated | 2026-12-27 |
| Frontend Framework | Next.js App Router |
| Language | TypeScript |
| Backend | Spring Boot REST API |
| Primary Database | PostgreSQL |

---

## 1. Purpose

This document defines the frontend architecture, interaction model, visual direction, navigation, authentication integration, and implementation phases for Never Solve It Twice.

The frontend provides an accessible engineering knowledge workspace through which developers can:

- Select an organization and project they are authorized to access.
- Submit engineering issues with relevant technical context.
- Request AI-assisted investigation.
- Review investigation results and supporting historical knowledge.
- Record resolutions and submit them for verification.
- Create reusable learning proposals from verified resolutions.
- Review, approve, reject, or request changes to learning proposals when authorized.

The frontend must communicate the distinction between verified knowledge, AI-generated hypotheses, and unresolved investigations.

It must not present AI-generated output as verified engineering knowledge.

### 1.1 Design objectives

1. Make the primary developer workflow understandable without API tooling.
2. Make evidence and provenance visible when presenting historical knowledge.
3. Communicate asynchronous investigation and indexing states honestly.
4. Respect organization and project access boundaries.
5. Keep authentication credentials out of browser-accessible JavaScript.
6. Provide a consistent, accessible experience in light and dark themes.
7. Keep the frontend modular and maintainable as product capabilities expand.

### 1.2 Architectural boundaries

The frontend is a presentation and interaction layer.

The Spring Boot backend remains responsible for:

- Authentication and token validation.
- Organization and project membership.
- Authorization and review permissions.
- Issue and resolution lifecycle.
- Verification decisions.
- Learning proposal lifecycle.
- Knowledge retrieval and indexing.
- AI investigation execution.
- Persistence and audit-relevant business operations.

The frontend must not independently determine whether a user is authorized to access a resource.

---

## 2. Product and User Context

### 2.1 Primary users

#### Developer

A developer uses the workspace to:

- Find a project.
- Submit an issue.
- Review previous solutions.
- Request an investigation when necessary.
- Record the actual resolution.
- Submit a resolution for verification.
- Propose reusable knowledge.

#### Knowledge reviewer

A reviewer can:

- View learning proposals.
- Inspect their source resolution and verification evidence.
- Approve proposals.
- Reject proposals.
- Request changes.
- Review proposal history.

Review capability is independent of the user's organization role. The frontend must use backend-provided permissions and responses rather than infer review access from a role name.

#### Organization and project administrator

Administrators manage organizations, projects, and project membership according to their backend permissions.

An organization administrator must not automatically receive access to every project's issues or knowledge.

### 2.2 Primary product journey

The intended end-to-end experience is:

1. The developer signs in.
2. The developer selects an organization and project.
3. The developer submits an issue with technical context.
4. The developer requests an investigation.
5. The frontend displays investigation progress.
6. The developer reviews the completed investigation and its supporting knowledge.
7. The developer records the actual resolution.
8. The resolution is submitted for verification.
9. A verified resolution can become the source of a learning proposal.
10. An authorized reviewer reviews the proposal.
11. An approved learning is indexed and becomes available through project-scoped knowledge retrieval.

The frontend should make each stage understandable without implying that one stage automatically guarantees the next.

---

## 3. Visual Design Direction

### 3.1 Product identity

Never Solve It Twice should feel like a refined engineering knowledge workspace.

It should not resemble:

- A generic AI chat application.
- A generic analytics dashboard.
- A terminal emulator.
- A collection of unrelated cards.
- A marketing landing page.

The interface should communicate precision, dependability, and thoughtful engineering.

### 3.2 Visual principles

1. **Evidence before conclusions**

   Historical evidence, verification information, and limitations should be easy to inspect.

2. **Clear knowledge states**

   Verified solutions, AI hypotheses, unresolved investigations, and failed operations must be visually distinguishable.

3. **Visible project context**

   The current organization and project should remain apparent throughout project-specific workflows.

4. **Honest progress**

   Queued investigations, active processing, completed indexing, and failures must have distinct representations.

5. **Functional restraint**

   Every visual element should help users understand information or complete an action.

### 3.3 Typography

Use an editorial typography system with a clear distinction between:

- Page titles.
- Section headings.
- Body text.
- Supporting descriptions.
- Technical identifiers and code-like values.

Choose a readable sans-serif family for interface text and a suitable monospace family only for technical content such as error signatures, version identifiers, and identifiers.

Avoid relying on monospace typography for the entire application.

Typography should remain readable at common desktop and mobile widths.

### 3.4 Color and surfaces

Use warm neutral surfaces and restrained accent colors.

The design system should define semantic tokens rather than scattering raw color values throughout components.

Required semantic categories include:

- Background.
- Surface.
- Elevated surface.
- Primary text.
- Secondary text.
- Muted text.
- Border.
- Focus indicator.
- Primary action.
- Success.
- Warning.
- Error.
- Informational status.

Status must never be communicated through color alone. Pair color with readable labels and, where appropriate, icons.

Avoid glowing AI gradients, excessive saturation, decorative gradient text, and unnecessary glass effects.

### 3.5 Light and dark themes

Both themes are required.

- Light theme is the default.
- Dark theme is user-selectable.
- When no explicit user preference exists, respect the operating system preference.
- Theme selection should persist across navigation and reloads.
- Theme tokens must preserve contrast and semantic meaning in both themes.
- Theme changes must not alter application behavior.

### 3.6 Layout

Prefer:

- A persistent application shell.
- A clear navigation hierarchy.
- Consistent content widths.
- Strong page-level hierarchy.
- Deliberate whitespace.
- Readable technical detail layouts.
- Responsive layouts that adapt to available space.

Do not put every section inside a card. Use borders, spacing, typography, and grouping where they communicate structure more effectively.

---

## 4. Application Navigation and Routes

### 4.1 Route organization

The frontend will use the Next.js App Router.

Proposed route structure:

    frontend/
      src/
        app/
          (auth)/
            login/
              page.tsx
            register/
              page.tsx

          (workspace)/
            layout.tsx
            dashboard/
              page.tsx

            organizations/
              page.tsx
              [organizationId]/
                page.tsx
                projects/
                  page.tsx
                  [projectId]/
                    page.tsx

                    issues/
                      page.tsx
                      new/
                        page.tsx
                      [issueId]/
                        page.tsx
                        investigate/
                          page.tsx

                    knowledge/
                      page.tsx
                      [learningId]/
                        page.tsx

                    learning-proposals/
                      page.tsx
                      [proposalId]/
                        page.tsx

                    review/
                      page.tsx

          api/
            auth/
              register/
                route.ts
              login/
                route.ts
              session/
                route.ts
              refresh/
                route.ts
              logout/
                route.ts
            backend/
              [...path]/
                route.ts

          layout.tsx
          page.tsx
          globals.css

        features/
          auth/
          organizations/
          projects/
          issues/
          investigations/
          knowledge/
          learning-proposals/
          review/

        components/
          ui/
          layout/
          feedback/

        lib/
          api/
          auth/
          validation/
          utils/

        styles/

      public/

      package.json
      tsconfig.json

This is a proposed organization, not an existing repository structure.

The exact route set may evolve as the implementation progresses, but feature boundaries should remain consistent.

### 4.2 Navigation hierarchy

The application shell should provide:

- Organization selector.
- Project selector when an organization is selected.
- Project-level navigation.
- User/session menu.
- Theme selector.

Project-level navigation should include:

- Overview.
- Issues.
- Knowledge.
- Learning proposals.
- Review queue, when the user has review capability.

Do not display navigation options as proof of authorization. The backend remains authoritative.

### 4.3 Route access

Unauthenticated users should be directed to login before accessing workspace routes.

Authenticated users must still be checked against backend authorization when loading organization, project, issue, or knowledge resources.

The frontend should handle:

- Missing resources.
- Unauthorized access.
- Forbidden operations.
- Archived projects.
- Expired sessions.
- Invalid route identifiers.

A hidden navigation item is not an authorization mechanism.

---

## 5. Frontend Technical Architecture

### 5.1 Framework

Use:

- Next.js App Router.
- TypeScript.
- React Server Components by default.
- Client Components only where browser interaction or client-side state is necessary.

Examples of appropriate Client Component use:

- Theme selector.
- Interactive forms.
- Project selector.
- Investigation polling.
- Review actions.
- Dialogs and menus.

Avoid turning entire route trees into Client Components without a clear requirement.

### 5.2 Feature-based organization

The application should be organized around product capabilities.

| Feature | Responsibility |
|---|---|
| auth | Login, registration, session state |
| organizations | Organization selection and creation |
| projects | Project selection and management |
| issues | Issue submission and issue details |
| investigations | Analysis status and investigation results |
| knowledge | Knowledge search and learning details |
| learning-proposals | Proposal creation and editing |
| review | Review queue and reviewer actions |

Each feature may contain:

- Components.
- Types.
- Schemas.
- API functions.
- Hooks.
- Feature-specific utilities.

Shared UI primitives must remain independent of business-specific behavior.

### 5.3 Shared components

#### UI components

Examples:

- Button.
- Input.
- Textarea.
- Select.
- Badge.
- Dialog.
- Dropdown.
- Tabs.
- Table.
- Tooltip.
- Skeleton.
- Alert.

#### Layout components

Examples:

- Application shell.
- Sidebar.
- Header.
- Breadcrumbs.
- Organization selector.
- Project selector.
- Page container.

#### Feedback components

Examples:

- Loading state.
- Empty state.
- Error state.
- Access-denied state.
- Confirmation dialog.
- Toast notification.

Shared components should provide consistent behavior and accessibility.

### 5.4 State management

Start with:

- React state for local interactions.
- URL parameters for navigable filters and selections where appropriate.
- Server Components for initial server-side data retrieval.
- A typed API client for backend communication.

Introduce TanStack Query when client-side caching, polling, mutation coordination, or invalidation provides meaningful value.

Do not introduce a global state library without a demonstrated need.

---

## 6. Authentication and Backend-for-Frontend

### 6.1 Architecture

The browser should communicate with the Next.js application.

Next.js Route Handlers act as a same-origin Backend-for-Frontend (BFF), forwarding authorized requests to the Spring Boot API.

    Browser
       |
       | Same-origin requests
       v
    Next.js application
       |
       | HttpOnly session cookies
       | Server-side access token handling
       v
    Next.js BFF
       |
       | Authorization: Bearer <access-token>
       v
    Spring Boot REST API
       |
       v
    PostgreSQL

The browser must not receive or store raw access or refresh tokens in JavaScript-accessible storage.

### 6.2 Backend authentication contract

Existing Spring Boot routes:

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/v1/auth/register` | Register user |
| POST | `/api/v1/auth/login` | Authenticate user |
| GET | `/api/v1/auth/me` | Get authenticated user identity |
| POST | `/api/v1/auth/refresh` | Rotate refresh token |
| POST | `/api/v1/auth/logout` | Revoke refresh token |

Important DTOs:

- `RegisterRequest(email, password, displayName)`
- `RegistrationResponse(id, email, displayName, status)`
- `LoginRequest(email, password)`
- `LoginResponse(accessToken, tokenType, expiresAt, refreshToken, refreshExpiresAt)`
- `AuthenticatedUserResponse(userId, authenticated)`
- `RefreshRequest(refreshToken)`
- `RefreshResponse(accessToken, tokenType, expiresAt, refreshToken, refreshExpiresAt)`

The `/me` response currently provides the user ID and authentication state. The frontend must not assume that it also returns email or display name.

### 6.3 BFF session handling

The BFF should:

1. Receive login credentials.
2. Forward them to the backend login endpoint.
3. Receive the access and refresh tokens.
4. Store them in secure, HttpOnly cookies.
5. Return only non-sensitive session information to the browser.
6. Attach the access token to backend requests server-side.
7. Refresh access tokens when required.
8. Replace cookies after successful refresh rotation.
9. Clear the session after logout or unrecoverable refresh failure.

Cookie settings should include:

- `HttpOnly`.
- `Secure` in production.
- An appropriate `SameSite` policy.
- Restricted path.
- Appropriate expiration.
- No unnecessary broad domain scope.

Development configuration may require `Secure` to be disabled for local HTTP testing. Production must use HTTPS.

### 6.4 Refresh-token concurrency

The backend rotates refresh tokens.

Concurrent refresh requests using the same refresh token may trigger reuse detection and revoke the active token family.

Therefore:

- The BFF must coordinate refresh operations.
- A single-flight refresh mechanism should prevent simultaneous refresh attempts for the same session.
- Failed refresh operations must not be retried indefinitely.
- A failed or invalid refresh must clear the session.

An in-process coordinator is acceptable for an initial single-instance deployment.

A multi-instance deployment requires distributed coordination or a backend refresh strategy designed to safely handle concurrent requests.

### 6.5 CSRF protection

The backend is stateless and currently has CSRF disabled.

Because the BFF uses cookies, cookie-authenticated mutating requests require CSRF protection.

The BFF should implement:

- Origin validation for state-changing requests.
- A CSRF token strategy.
- Rejection of unexpected cross-origin requests.
- Appropriate cookie settings.

HttpOnly cookies alone do not prevent CSRF.

### 6.6 Proposed frontend authentication endpoints

These are Next.js BFF routes, not existing Spring Boot routes.

| Method | Frontend endpoint | Responsibility |
|---|---|---|
| POST | `/api/auth/register` | Registration proxy |
| POST | `/api/auth/login` | Login and cookie creation |
| GET | `/api/auth/session` | Current frontend session |
| POST | `/api/auth/refresh` | Controlled token refresh |
| POST | `/api/auth/logout` | Logout and cookie clearing |
| GET, POST, PATCH, DELETE | `/api/backend/[...path]` | Authenticated backend proxy |

The BFF proxy must forward only explicitly supported HTTP methods and must restrict requests to the configured backend API origin and approved API paths. It must not become an unrestricted URL proxy. Authentication headers and other sensitive headers must be constructed server-side rather than trusted from browser input.
---

## 7. Backend Integration Contracts

### 7.1 API client

All backend communication should use a centralized, typed API integration layer.

Responsibilities include:

- Base URL configuration.
- Request serialization.
- Response parsing.
- Authentication forwarding.
- Correlation ID propagation where appropriate.
- Error normalization.
- Timeout handling.
- Safe handling of unexpected responses.

Feature components should not construct backend URLs or manage authorization headers independently.

The backend base URL must be configured through server-only environment variables.

Never expose backend credentials, JWT signing secrets, or provider API keys through `NEXT_PUBLIC_*` variables.

### 7.2 Error handling

The backend error response is:

`ApiErrorResponse(code, message, correlationId, fieldErrors, details)`

The frontend should preserve useful backend error information while presenting concise, understandable messages.

Important cases:

| HTTP status | Expected frontend behavior |
|---|---|
| 400 | Show validation or request error |
| 401 | Attempt controlled session recovery where appropriate; otherwise redirect to login |
| 403 | Show access-denied state |
| 404 | Show resource-not-found state |
| 409 | Explain the conflict and provide a safe recovery path |
| 429 | Show rate-limit feedback |
| 5xx | Show service error and retry guidance where safe |
| Network failure | Show connectivity feedback |

Do not expose stack traces, internal exception messages, or secrets.

Preserve the backend correlation ID for troubleshooting.

### 7.3 Organization APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| GET | `/api/v1/organizations` |
| POST | `/api/v1/organizations` |

Relevant DTOs:

- `CreateOrganizationRequest(name, slug)`
- `OrganizationResponse(id, name, slug, createdBy, createdAt)`
- `OrganizationSummaryResponse(id, name, slug, role)`

Organization listing should use the backend-provided organization role.

### 7.4 Project APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| GET | `/api/v1/organizations/{organizationId}/projects` |
| POST | `/api/v1/organizations/{organizationId}/projects` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/members` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/members` |
| PATCH | `/api/v1/organizations/{organizationId}/projects/{projectId}/members/{userId}` |
| DELETE | `/api/v1/organizations/{organizationId}/projects/{projectId}/members/{userId}` |

Relevant DTOs:

- `CreateProjectRequest(name, slug, description)`
- `ProjectResponse(id, organizationId, name, slug, description, createdBy, status, createdAt)`
- `ProjectSummaryResponse(id, organizationId, name, slug, description, role, canReview, status, createdAt)`

The project selector should display projects available to the authenticated user.

Use `canReview` and backend authorization outcomes for review-related UI decisions.

### 7.5 Issue APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}` |

Issue creation uses:

`CreateIssueRequest(title, description, component, errorSignature, environment, affectedVersion)`

Issue details are returned through `IssueResponse`.

The issue form should support:

- Title.
- Description.
- Component.
- Error signature.
- Environment.
- Affected version.

Title and description are required by the backend. Optional fields should remain optional in the frontend.

Do not impose undocumented backend constraints on optional fields.

### 7.6 Issue investigation APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/analyses` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/analyses` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/analyses/{analysisId}` |

The POST request currently has no request body.

The response is `IssueAnalysisResponse` with:

- `id`
- `organizationId`
- `projectId`
- `issueId`
- `requestedBy`
- `status`
- `attemptNumber`
- `provider`
- `model`
- `result`
- `errorCode`
- `errorMessage`
- `startedAt`
- `completedAt`
- `version`
- `createdAt`
- `updatedAt`

Supported statuses:

- `QUEUED`
- `PROCESSING`
- `COMPLETED`
- `FAILED`

The frontend should poll the analysis resource while it is queued or processing.

Polling must:

- Stop after completion or failure.
- Stop when the user leaves the relevant workflow where practical.
- Avoid excessive request frequency.
- Handle temporary network errors.
- Provide a visible processing state.
- Avoid creating another analysis request merely because a polling request failed.

The current API exposes a serialized JSON string in `result`. The frontend must parse it defensively.

### 7.7 Investigation report schema

The current report has schema version 1:

    {
      "schemaVersion": 1,
      "analysis": {
        "summary": "...",
        "probableRootCause": "...",
        "contributingFactors": [],
        "investigationSteps": [],
        "suggestedFixes": [],
        "confidence": 0.92
      },
      "retrievalMode": "HYBRID",
      "evidence": []
    }

Supported retrieval modes:

- `HYBRID`
- `LEXICAL`

The analysis section contains:

- Summary.
- Probable root cause.
- Contributing factors.
- Investigation steps.
- Suggested fixes.
- Confidence.

The evidence section contains persisted learning evidence, including:

- Learning ID.
- Revision.
- Applicability.
- Applicability reason.
- Problem.
- Symptoms.
- Component.
- Root cause.
- Resolution steps.
- Preconditions.
- Affected versions.
- Verification.
- Limitations.
- Rollback.
- Tags.

The frontend must validate the schema version and required fields before rendering the report.

Unknown schema versions should produce a safe unsupported-result state rather than a broken page.

Do not claim that individual AI-generated statements have verified evidence citations. The current report does not provide explicit claim-to-evidence references.

Provider and model information are separate fields on `IssueAnalysisResponse`.

### 7.8 Resolution APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions/{resolutionId}/submit-for-verification` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions/{resolutionId}/verifications` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/issues/{issueId}/resolutions/{resolutionId}/verifications` |

The frontend should keep resolution recording and verification submission as distinct actions.

The frontend must not display a resolution as verified merely because it was submitted for verification.

### 7.9 Knowledge APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/learnings` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/learnings/{learningId}` |

Knowledge search should display relevant information from the backend, including applicability and provenance when provided.

The UI should distinguish:

- Supporting knowledge.
- Related knowledge.
- Not-applicable knowledge.
- Unknown applicability.

The frontend must not reinterpret these classifications as independent verification decisions.

### 7.10 Learning proposal APIs

Existing backend routes:

| Method | Endpoint |
|---|---|
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals` |
| PATCH | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}/submit` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}/request-changes` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}/reject` |
| GET | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}/reviews` |
| POST | `/api/v1/organizations/{organizationId}/projects/{projectId}/learning-proposals/{proposalId}/approve` |

The frontend should represent the proposal lifecycle explicitly.

Approval must be a deliberate reviewer action. The frontend must not automatically approve or publish a proposal.

The backend remains responsible for enforcing review permissions and self-review restrictions.

---

## 8. Investigation and Knowledge Experience

### 8.1 Issue submission

The issue submission page should prioritize useful technical context without overwhelming the developer.

Required fields:

- Title.
- Description.

Optional fields:

- Component.
- Error signature.
- Environment.
- Affected version.

Provide short examples or helper text where they improve input quality.

Do not make optional technical fields mandatory simply to satisfy the AI workflow.

### 8.2 Investigation progress

The investigation page should clearly show:

- Issue context.
- Current analysis status.
- Provider and model when available.
- Start and completion timestamps when available.
- Error information when the analysis fails.
- A clear retry or recovery action when supported.

Queued and processing states must not be presented as completed results.

### 8.3 Investigation result

The completed investigation should have a clear hierarchy:

1. Summary.
2. Probable root cause.
3. Confidence.
4. Contributing factors.
5. Investigation steps.
6. Suggested fixes.
7. Supporting historical evidence.

The interface must label model-generated analysis as advisory.

Confidence must not be presented as a guarantee of correctness.

### 8.4 Evidence presentation

Evidence should be independently inspectable.

For each evidence item, show useful available fields:

- Problem.
- Applicability and its reason.
- Component.
- Root cause.
- Resolution steps.
- Preconditions.
- Affected versions.
- Verification.
- Limitations.
- Rollback.
- Learning identifier and revision.

Do not hide limitations or verification information behind a secondary interaction if they materially affect whether the learning can be applied.

### 8.5 No-match and failure states

An empty evidence list is a valid successful retrieval outcome.

The UI should distinguish:

- Investigation completed with no supporting evidence.
- Investigation completed with supporting evidence.
- Investigation failed.
- Investigation still processing.
- Result could not be interpreted because its schema is unsupported.

Do not invent retrieval modes for empty results or backend failures.

### 8.6 Resolution and verification

The developer should be able to record the actual fix independently of AI suggestions.

The UI should distinguish:

- Resolution recorded.
- Pending verification.
- Verified.
- Verification failed.
- Withdrawn.

The frontend must use backend responses as the authority for lifecycle transitions.

---

## 9. Loading, Empty, Error, and Async States

Every major page should define its expected states.

| State | Expected presentation |
|---|---|
| Initial loading | Appropriate skeleton or loading indicator |
| Empty | Explain what is missing and provide a useful next action |
| Success | Show requested information |
| Validation error | Show field-level and form-level feedback |
| Unauthorized | Redirect to authentication or recover session |
| Forbidden | Explain that access is unavailable |
| Not found | Explain that the requested resource does not exist |
| Network error | Provide retry guidance |
| Server error | Show a concise error and correlation ID when available |
| Async processing | Show honest progress and avoid duplicate submissions |

Actions that can create duplicate resources should have pending states and appropriate interaction protection.

Do not assume that retrying every failed request is safe. In particular, creation and token-rotation requests require deliberate handling.

---

## 10. Accessibility and Responsive Design

### 10.1 Accessibility target

Target WCAG 2.2 AA.

Requirements include:

- Semantic HTML.
- Keyboard-accessible navigation and controls.
- Visible focus indicators.
- Correct form labels.
- Accessible validation messages.
- Appropriate heading hierarchy.
- Sufficient text and non-text contrast.
- Screen-reader-friendly status updates.
- Accessible dialogs and menus.
- Reduced-motion support.

Status and applicability must never rely on color alone.

### 10.2 Responsive behavior

The application should support:

- Desktop engineering workflows.
- Tablet layouts.
- Mobile access to essential functionality.

On smaller screens:

- Navigation may collapse into an accessible menu.
- Tables should adapt without losing important information.
- Technical content should wrap or scroll safely.
- Forms should remain usable.
- Evidence and investigation results should preserve their hierarchy.

Do not simply shrink the desktop layout.

### 10.3 Motion

Use motion only when it improves understanding.

Examples:

- Menu transitions.
- Dialog transitions.
- Subtle navigation feedback.
- Loading-state transitions.

Respect reduced-motion preferences.

Avoid decorative animations, unnecessary bouncing, and layout movement.

---

## 11. Security Requirements

1. Never expose JWT signing secrets or provider API keys to the browser.
2. Do not store access or refresh tokens in local storage or session storage.
3. Use secure HttpOnly cookies through the BFF.
4. Implement CSRF and origin protection for cookie-authenticated mutations.
5. Keep backend authorization authoritative.
6. Do not trust organization or project identifiers supplied by the browser.
7. Do not assume a hidden button prevents an unauthorized API request.
8. Avoid logging passwords, tokens, or sensitive request bodies.
9. Validate data at the frontend boundary while retaining backend validation.
10. Treat AI output and historical knowledge content as untrusted data.
11. Render user-provided content safely; do not interpret it as executable HTML.
12. Preserve correlation IDs for troubleshooting without exposing internal stack traces.

---

## 12. Environment Configuration

Frontend configuration should be separated by environment.

Expected server-side configuration includes:

    BACKEND_API_BASE_URL=http://localhost:8080

This is an initial local-development example, not a confirmed deployment address. The actual backend port and deployment URL must be verified against the runtime configuration before implementation.

The frontend should fail clearly when required configuration is missing.

Secrets and server-only values must not use the `NEXT_PUBLIC_` prefix.

An example environment file may contain placeholders, but must never contain real secrets.

---

## 13. Implementation Phases

Implementation should proceed in small, reviewable phases.

### Phase 1: Frontend foundation

- Create the Next.js App Router application.
- Configure TypeScript and linting.
- Establish the feature-based directory structure.
- Add global styles and semantic design tokens.
- Implement light and dark themes.
- Build the application shell and responsive navigation.
- Establish shared UI primitives.

Exit criteria:

- Application starts locally.
- Both themes work.
- Navigation shell is responsive.
- Accessibility basics are in place.

### Phase 2: Authentication and BFF

- Implement the typed backend API client.
- Implement registration and login BFF routes.
- Implement secure cookie handling.
- Implement session retrieval.
- Implement refresh coordination.
- Implement logout.
- Add CSRF and origin protection.
- Handle authentication and authorization errors.

Exit criteria:

- Users can register and sign in.
- Tokens remain inaccessible to browser JavaScript.
- Session recovery works.
- Logout clears the session.
- Invalid sessions are handled safely.

### Phase 3: Organization and project workspace

- Organization listing.
- Organization creation.
- Project listing.
- Project creation.
- Organization and project selection.
- Project membership views where supported.

Exit criteria:

- A user can select an authorized project.
- Project context remains visible.
- Backend access restrictions are respected.

### Phase 4: Issue management

- Issue list.
- Issue creation.
- Issue detail.
- Technical context presentation.
- Validation and error handling.

Exit criteria:

- A developer can create and inspect an issue without API tooling.

### Phase 5: Investigation experience

- Request an investigation.
- Display queued and processing states.
- Poll analysis status.
- Parse and validate report schema version 1.
- Display investigation results.
- Display supporting evidence.
- Handle empty evidence and failures.

Exit criteria:

- A developer can request an investigation and inspect its result.
- The UI distinguishes AI advice from verified knowledge.
- Async progress and errors are accurately represented.

### Phase 6: Resolution and knowledge lifecycle

- Record resolutions.
- Submit resolutions for verification.
- Display verification history.
- Create and edit learning proposals.
- Submit proposals.
- Display proposal lifecycle and provenance.

Exit criteria:

- A developer can complete the resolution and proposal workflow.

### Phase 7: Knowledge review

- Knowledge search and listing.
- Learning detail and provenance.
- Proposal review queue.
- Review details.
- Approve, reject, and request changes.
- Permission-aware interactions.

Exit criteria:

- Authorized reviewers can complete the review workflow.
- Unauthorized users cannot perform reviewer actions.

### Phase 8: Quality and release readiness

- Frontend unit tests.
- Component and integration tests.
- API contract tests.
- Authentication and authorization tests.
- Accessibility review.
- Responsive layout review.
- Error-state review.
- End-to-end primary workflow.
- Production environment configuration review.

Exit criteria:

- The primary product journey works without API tooling.
- Important authorization boundaries are respected.
- Failure states are understandable.
- Both themes are usable.
- The application is suitable for a controlled demonstration.

---

## 14. Testing Strategy

### 14.1 Unit tests

Cover:

- Validation schemas.
- API response parsing.
- Investigation report parsing.
- Session helpers.
- Error normalization.
- Status presentation.
- Applicability presentation.

### 14.2 Component tests

Cover:

- Forms.
- Navigation.
- Theme selection.
- Investigation status.
- Evidence presentation.
- Review actions.
- Loading and empty states.

### 14.3 Integration tests

Cover:

- BFF authentication flow.
- Token refresh.
- Logout.
- Backend proxy behavior.
- Error mapping.
- Investigation polling.
- Report schema handling.

### 14.4 End-to-end tests

The most important workflow is:

1. Register or sign in.
2. Select an organization.
3. Select a project.
4. Create an issue.
5. Request an investigation.
6. Inspect the result.
7. Review historical evidence.
8. Record a resolution.
9. Submit it for verification.
10. Create and submit a learning proposal.
11. Complete the review workflow using an authorized reviewer account.

Also test access denial across project boundaries.

---

## 15. Constraints and Explicit Non-Goals

The initial frontend will not:

- Execute shell commands.
- Modify source code.
- Create commits or pull requests.
- Deploy applications.
- Automatically verify resolutions.
- Automatically approve learning proposals.
- Bypass backend authorization.
- Access unrestricted external URLs on behalf of the AI.
- Present unverified AI output as established knowledge.
- Implement a separate frontend-owned investigation engine.

The frontend is an interface to the existing backend capabilities, not a second implementation of their business logic.

---

## 16. Decisions Requiring Verification

The following points must be confirmed during implementation rather than assumed:

1. Actual backend runtime port and deployment URL.
2. Frontend and backend deployment topology.
3. Cookie behavior under the selected deployment topology.
4. Whether the initial deployment is single-instance or multi-instance.
5. Exact request and response DTOs for resolution and learning proposal operations.
6. Whether any backend pagination or filtering capabilities are added.
7. Whether the review queue requires a dedicated listing endpoint; the currently inspected routes expose proposal-specific review operations but do not establish a dedicated queue endpoint.
8. Whether a dedicated dashboard summary endpoint is introduced.

Where a required backend capability does not exist, the frontend must not fabricate it. The gap should be documented and addressed through an explicit backend design decision.

---

## 17. Acceptance Criteria

The frontend design is considered successfully implemented when:

- The application has a consistent light and dark theme.
- Users can authenticate through the BFF.
- Browser JavaScript cannot access raw JWTs.
- Organization and project selection use backend-authorized data.
- Developers can submit and inspect issues.
- Developers can request and monitor investigations.
- Investigation reports are parsed and displayed safely.
- Supporting knowledge and its limitations are visible.
- AI-generated suggestions are clearly distinguished from verified knowledge.
- Developers can record resolutions and submit them for verification.
- Learning proposals can be created and reviewed.
- Review actions respect backend permissions.
- Project access boundaries are preserved.
- Loading, empty, failure, and forbidden states are handled.
- The primary journey works without API tooling.
- Accessibility and responsive behavior meet the stated targets.

---

## 18. References

The frontend design should remain aligned with:

- `Design/README.md`
- `Design/docs/design/product-requirements.md`
- `Design/docs/design/scope-and-use-cases.md`
- `Design/docs/design/api-specification.md`
- `Design/docs/design/security-design.md`
- `Design/docs/design/integration-design.md`
- `Design/docs/architecture/architecture-overview.md`
- `Design/docs/architecture/c4/level-2-container.md`
- `Design/docs/planning/implementation-roadmap.md`

The older API specification is a proposed v0.4.0 contract and is not the implementation source of truth. Actual backend controller mappings and DTOs take precedence until the API specification is reconciled with the implemented backend.

---