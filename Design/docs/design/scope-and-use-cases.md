# Scope, Actors, and Use Cases

**Status:** Revised v0.4.0 proposal

## In scope for MVP

- One organization can contain multiple projects.
- Users authenticate and receive project-scoped permissions.
- Issues, actual resolutions, learning proposals, approvals, and audit events are persisted.
- PostgreSQL + pgvector hybrid retrieval for approved knowledge.
- Bounded AI assistance for issue summarization, debugging hypotheses, and learning draft extraction.
- Reviewer workflow and asynchronous embedding/indexing.
- Basic dashboard for issue analysis, knowledge, and review queue.

## Explicitly out of scope

- Autonomous repository edits, shell execution, PR creation/merge, or deployment.
- Unrestricted GitHub/Bitbucket/Jira ingestion. Integrations may be added after consent, scopes, and data handling are designed.
- Automatic approval or automatic verification of a fix.
- Cross-organization knowledge sharing.
- Microservices, Kafka, Kubernetes, distributed agent swarms, and complex workflow engines.
- Guaranteed support for every vector database from day one.
- Storing full source code, secrets, production logs, or customer data by default.

## Actors and permissions

Authorization is scoped and capability-based. A user may hold an organization role and a separate project membership. Organization membership alone does not grant access to private project data. A project membership has one base role (`PROJECT_MAINTAINER`, `PROJECT_CONTRIBUTOR`, or `PROJECT_VIEWER`) and an optional `can_review` capability; the reviewer capability can coexist with contributor/maintainer permissions.

| Scope | Role | Capabilities |
|---|---|---|
| Organization | `ORG_OWNER` | All organization administration; delete organization; transfer ownership; manage org memberships and projects |
| Organization | `ORG_ADMIN` | Create projects; manage organization memberships; read organization audit logs; **no implicit access to project issues or learnings** |
| Organization | `ORG_MEMBER` | Organization membership only; access only projects where explicitly assigned |
| Project | `PROJECT_MAINTAINER` | Manage project settings and project memberships; project audit read; all contributor capabilities |
| Project | `can_review` capability (displayed as `PROJECT_REVIEWER`) | Review queue; approve, reject, request changes, supersede, deactivate; cannot approve own proposal |
| Project | `PROJECT_CONTRIBUTOR` | Submit/edit issues; run analysis; record/verify resolutions; draft/submit proposals; submit feedback; search approved learnings |
| Project | `PROJECT_VIEWER` | Read project issues, resolutions, execution results, and approved learnings |

`PROJECT_MAINTAINER` inherits contributor capabilities. `can_review` is an independent capability and may be granted to a contributor or maintainer; it does not itself grant issue/resolution write permissions. `PROJECT_VIEWER` cannot be granted `can_review` in the MVP. Persist the base role plus `can_review BOOLEAN NOT NULL DEFAULT FALSE` on `project_memberships`. Backend policy checks are authoritative; frontend hiding is not security. Reviewer identity must differ from proposer identity.

**Knowledge visibility is project-only in the MVP.** No organization-wide search or cross-project knowledge inheritance. `ORG_OWNER`/`ORG_ADMIN` may administer the organization but must be explicitly added to each project to read its private issues or learnings.

## Key use cases

### UC-01 — Reuse an existing fix
Developer submits issue → authorized search → candidate list with provenance and differences → developer confirms helpful/not helpful.

### UC-02 — Investigate a new issue
Search returns no applicable candidate or user chooses investigate → debugging agent returns hypotheses, evidence, next steps, risks, and uncertainty → developer investigates independently.

### UC-03 — Publish a verified learning
Developer records actual fix and verification → learning proposal generated → reviewer requests changes or approves → indexing job completes → knowledge becomes searchable.

### UC-04 — Correct obsolete knowledge
Maintainer/reviewer deactivates or supersedes a learning → retrieval excludes it immediately based on canonical relational lifecycle state → index cleanup/rebuild follows asynchronously.

### UC-05 — Handle provider outage
Search service reports unavailable; UI distinguishes it from no matches. Approved knowledge remains stored in PostgreSQL and can be reindexed after recovery.

## Three-developer example

- A and B are contributors in Project Atlas; C belongs to another project only.
- A verifies a fix and reviewer approves it.
- B can retrieve it because B has access to Atlas.
- C cannot retrieve it even if the query text is identical or semantically closer.
- If the fix is later superseded, B sees the replacement or a clear stale/withdrawn status rather than silently receiving the old fix.
