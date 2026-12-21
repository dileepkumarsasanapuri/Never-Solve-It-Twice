# Review Response — v0.4.1

This patch applies the minor documentation corrections and clarifies one proposal lifecycle transition. It does not change the v0.4.0 architecture decisions or authorize implementation.

## Applied corrections

1. Updated the knowledge-publishing sequence so reviewers retrieve proposal detail and then choose `request-changes` or `approve`; reviewers do not edit pending proposal content.
2. Defined the `CHANGES_REQUESTED` resubmission contract: the proposer must PATCH at least one content field, transitioning the proposal to `DRAFT` and incrementing its content revision. The proposer then calls `POST /learning-proposals/{proposalId}/submit` from `DRAFT`. A no-op PATCH and direct submit from `CHANGES_REQUESTED` are rejected; the latter returns `409 INVALID_PROPOSAL_STATE`.
3. Fixed the missing security section number, refresh-token wording, work-log version label, and changelog ordering.

## Scope and status

- No feature implementation has started.
- Phase 0 remains open pending the validations and sign-offs listed in the design review checklist.
- The v0.4.0 architecture and product decisions remain unchanged.
