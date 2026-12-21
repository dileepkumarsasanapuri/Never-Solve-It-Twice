# Product Requirements

**Status:** Revised v0.4.0 proposal

## 1. Problem

Engineering teams repeatedly diagnose similar failures because useful fixes remain buried in tickets, chat threads, pull requests, or individual memory. A new developer often repeats investigation even when a teammate previously solved the same underlying problem.

## 2. Product outcome

Reduce repeated engineering investigation by making verified, contextual, permission-scoped learnings discoverable at the moment a developer reports an issue.

## 3. Primary users

- **Developer:** submits issues, sees prior knowledge, investigates, records and verifies a resolution.
- **Knowledge reviewer:** reviews learning proposals and approves, rejects, or requests changes; proposer owns proposal-content edits.
- **Organization/project administrator:** manages membership, projects, and access.

A user may hold multiple capabilities. Authorization is permission-based and scoped; UI role labels do not replace backend checks.

## 4. Core user journey

1. Developer selects an authorized project and submits a problem with symptoms, error text, affected component, environment, and relevant version.
2. System retrieves approved knowledge visible to that developer.
3. System ranks candidates and explains similarities, differences, source, verification, and known limitations.
4. Developer confirms whether a candidate helped. If no candidate is sufficiently applicable, AI may provide investigation hypotheses and steps.
5. Developer records what actually fixed the issue and attaches verification evidence.
6. Learning agent drafts a reusable learning from the verified resolution.
7. Authorized reviewer approves or rejects the proposal, or requests changes with comments. The proposer edits the returned proposal and resubmits; reviewers do not directly mutate proposer-authored content.
8. Approved learning is indexed and becomes discoverable to authorized teammates.

## 5. Functional requirements

- FR-01: authenticate users and support organization membership.
- FR-02: create projects and manage project membership.
- FR-03: submit, view, and update engineering issues within authorized projects.
- FR-04: execute retrieval and persist execution status/results.
- FR-05: return candidates with provenance and applicability explanation.
- FR-06: distinguish no match, insufficient confidence, and provider failure.
- FR-07: generate debugging hypotheses only when retrieval is insufficient or the user requests investigation.
- FR-08: record actual resolution separately from AI output.
- FR-09: capture verification method, outcome, and evidence references.
- FR-10: generate learning proposals from verified resolutions.
- FR-11: require authorized human approval before activation/indexing.
- FR-12: support reject, request-changes, supersede, deactivate, and reindex workflows.
- FR-13: enforce organization/project access for every API and retrieval query.
- FR-14: maintain audit history for security-sensitive actions and knowledge lifecycle transitions.
- FR-15: expose operational state for failed model calls and indexing jobs.

## 6. Access and visibility model

Knowledge and issue visibility is project-only in the MVP. Organization membership does not grant project access. `ORG_ADMIN` may administer organization membership and projects but must be explicitly added to a project to read its private issues or learnings. The canonical organization/project role matrix is defined in `scope-and-use-cases.md`.

## 7. Non-functional requirements

- Security: tenant isolation, least privilege, secret redaction, auditability.
- Reliability: durable workflow state, idempotent jobs, bounded retries, explicit failure states.
- Explainability: each candidate links to source issue/resolution and records why it was retrieved.
- Performance: p95 under 2 seconds for database-only retrieval at the documented demo workload; AI-assisted analysis is asynchronous and measured separately.
- Maintainability: modular monolith, explicit ports/adapters, Flyway migrations, automated tests.
- Portability: no business logic tied to Meko or a single LLM provider.

## 8. MVP acceptance criteria

- Developer A can create an issue, record a verified fix, and submit a learning proposal.
- A reviewer must approve before it becomes retrievable.
- Developer B in the same authorized project can retrieve the learning for a paraphrased issue.
- A user outside the project cannot retrieve it, including through broad semantic queries.
- Similar symptoms with a different root cause do not get presented as a confident applicable fix.
- A memory/embedding/LLM outage is represented explicitly and does not erase approved knowledge.
- Duplicate jobs do not create duplicate active index entries.
- Audit records identify who approved or changed the learning.

## 9. Success measures

Measure confirmed reuse rate (distinct retrieved learning/issue pairs marked `HELPFUL` divided by distinct pairs with a submitted reuse outcome, with `NOT_TRIED` excluded), retrieval precision@k, false-positive applicability rate, time-to-confirmed-resolution, abstention quality, indexing delay, and provider failure rate. Do not claim productivity gains from generated suggestions alone.
