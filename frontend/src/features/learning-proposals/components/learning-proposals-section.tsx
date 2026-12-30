"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";

interface LearningProposal {
  id: string;
  sourceResolutionId: string;
  proposerId: string;
  problem: string;
  symptoms: string;
  component: string;
  rootCause: string;
  resolutionSteps: string;
  preconditions: string | null;
  affectedVersions: string[];
  verification: string;
  limitations: string | null;
  rollback: string | null;
  tags: string[];
  lifecycleStatus: string;
  indexingStatus: string;
  revision: number;
  version: number;
  supersedesLearningId?: string | null;
  supersededByLearningId?: string | null;
  createdAt: string;
  updatedAt: string;
}

type ReviewAction = "approve" | "request-changes" | "reject" | "revoke";

interface EditableProposalDraft {
  problem: string;
  symptoms: string;
  component: string;
  rootCause: string;
  resolutionSteps: string;
  preconditions: string;
  affectedVersions: string;
  verification: string;
  limitations: string;
  rollback: string;
  tags: string;
}

function toEditableDraft(proposal: LearningProposal): EditableProposalDraft {
  return {
    problem: proposal.problem,
    symptoms: proposal.symptoms,
    component: proposal.component,
    rootCause: proposal.rootCause,
    resolutionSteps: proposal.resolutionSteps,
    preconditions: proposal.preconditions ?? "",
    affectedVersions: proposal.affectedVersions.join(", "),
    verification: proposal.verification,
    limitations: proposal.limitations ?? "",
    rollback: proposal.rollback ?? "",
    tags: proposal.tags.join(", "),
  };
}

interface LearningProposalsSectionProps {
  organizationId: string;
  projectId: string;
  proposals: LearningProposal[];
  totalCount?: number;
  eligibleReplacements?: LearningProposal[];
  pagination?: React.ReactNode;
  currentUserId: string;
  canReview: boolean;
  projectActive: boolean;
}

function statusLabel(status: string): string {
  return status.replaceAll("_", " ").toLowerCase();
}

function indexingDescription(status: string): string {
  switch (status) {
    case "PENDING":
      return "Indexing pending";
    case "PROCESSING":
      return "Indexing in progress";
    case "INDEXED":
      return "Indexed and available for retrieval";
    case "RETRYING":
      return "Indexing will be retried";
    case "FAILED":
      return "Indexing failed";
    case "STALE":
      return "Index is out of date";
    default:
      return statusLabel(status);
  }
}

function lifecycleClasses(status: string): string {
  if (status === "APPROVED") {
    return "border-primary/30 bg-primary/10 text-primary";
  }

  if (status === "REJECTED" || status === "REVOKED") {
    return "border-error/30 bg-error/10 text-error";
  }

  return "border-border bg-background text-secondary";
}

function indexingClasses(status: string): string {
  if (status === "INDEXED") {
    return "border-primary/30 bg-primary/10 text-primary";
  }

  if (status === "FAILED") {
    return "border-error/30 bg-error/10 text-error";
  }

  return "border-border bg-background text-secondary";
}

function formatDate(value: string): string {
  const date = new Date(value);

  if (Number.isNaN(date.getTime())) {
    return "Unknown date";
  }

  return new Intl.DateTimeFormat("en-IN", {
    dateStyle: "medium",
    timeStyle: "medium",
    timeZone: "Asia/Kolkata",
  }).format(date);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function responseErrorMessage(value: unknown): string | null {
  if (isRecord(value) && typeof value.message === "string") {
    return value.message;
  }

  return null;
}

export function LearningProposalsSection({
  organizationId,
  projectId,
  proposals,
  totalCount,
  eligibleReplacements,
  pagination,
  currentUserId,
  canReview,
  projectActive,
}: LearningProposalsSectionProps) {
  const router = useRouter();

  const [comments, setComments] = useState<Record<string, string>>({});
  const [supersedeComments, setSupersedeComments] = useState<
    Record<string, string>
  >({});
  const [replacementIds, setReplacementIds] = useState<Record<string, string>>(
    {},
  );
  const [editingProposalId, setEditingProposalId] = useState<string | null>(
    null,
  );
  const [editDraft, setEditDraft] = useState<EditableProposalDraft | null>(
    null,
  );
  const [pendingProposalId, setPendingProposalId] = useState<string | null>(
    null,
  );
  const [pendingIndexingAction, setPendingIndexingAction] = useState<
    "retry-indexing" | "reindex" | null
  >(null);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const reviewableProposals = proposals.filter(
    (proposal) =>
      proposal.lifecycleStatus === "PENDING_REVIEW" &&
      proposal.proposerId !== currentUserId,
  );

  async function handleReview(
    proposal: LearningProposal,
    action: ReviewAction,
  ) {
    const reviewComments = (comments[proposal.id] ?? "").trim();

    setError(null);
    setSuccess(null);

    if (!reviewComments) {
      setError("Review comments are required before submitting a decision.");
      return;
    }

    if (reviewComments.length > 5000) {
      setError("Review comments must be 5000 characters or fewer.");
      return;
    }

    setPendingProposalId(proposal.id);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposal.id}/${action}`,
        {
          method: "POST",
          credentials: "same-origin",
          cache: "no-store",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
            "If-Match": `"${proposal.version}"`,
          },
          body: JSON.stringify({ comments: reviewComments }),
        },
      );

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            "Unable to complete this review action. Please try again.",
        );
      }

      const actionLabel =
        action === "approve"
          ? "approved"
          : action === "reject"
            ? "rejected"
            : action === "revoke"
              ? "revoked"
              : "returned for changes";

      setComments((current) => ({
        ...current,
        [proposal.id]: "",
      }));

      setSuccess(
        action === "approve"
          ? "Proposal approved. Knowledge indexing will happen asynchronously."
          : `Proposal ${actionLabel}.`,
      );

      router.refresh();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to complete the review. Check your connection and try again.",
      );
    } finally {
      setPendingProposalId(null);
    }
  }

  async function handleSubmit(proposal: LearningProposal) {
    setError(null);
    setSuccess(null);
    setPendingProposalId(proposal.id);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposal.id}/submit`,
        {
          method: "POST",
          credentials: "same-origin",
          cache: "no-store",
          headers: {
            Accept: "application/json",
            "X-CSRF-Token": csrfToken,
          },
        },
      );

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            "Unable to submit this proposal. Please try again.",
        );
      }

      setSuccess("Proposal submitted for review.");
      router.refresh();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to submit this proposal. Check your connection and try again.",
      );
    } finally {
      setPendingProposalId(null);
    }
  }

  async function handleSaveEdit(proposal: LearningProposal) {
    if (!editDraft) {
      return;
    }

    setError(null);
    setSuccess(null);

    const payload = {
      problem: editDraft.problem.trim(),
      symptoms: editDraft.symptoms.trim(),
      component: editDraft.component.trim(),
      rootCause: editDraft.rootCause.trim(),
      resolutionSteps: editDraft.resolutionSteps.trim(),
      preconditions: editDraft.preconditions.trim() || null,
      affectedVersions: editDraft.affectedVersions
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
      verification: editDraft.verification.trim(),
      limitations: editDraft.limitations.trim() || null,
      rollback: editDraft.rollback.trim() || null,
      tags: editDraft.tags
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
    };

    if (
      !payload.problem ||
      !payload.symptoms ||
      !payload.component ||
      payload.component.length > 150 ||
      !payload.rootCause ||
      !payload.resolutionSteps ||
      !payload.verification
    ) {
      setError(
        "Complete all required fields. Component must be 150 characters or fewer.",
      );
      return;
    }

    setPendingProposalId(proposal.id);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposal.id}`,
        {
          method: "PATCH",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
            "If-Match": `"${proposal.version}"`,
          },
          body: JSON.stringify(payload),
        },
      );

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            "Unable to save proposal updates. Please try again.",
        );
      }

      setEditingProposalId(null);
      setEditDraft(null);
      setSuccess(
        proposal.lifecycleStatus === "CHANGES_REQUESTED"
          ? "Proposal updated and moved back to draft. You can now submit it for review."
          : "Proposal updated.",
      );
      router.refresh();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to save proposal updates. Check your connection and try again.",
      );
    } finally {
      setPendingProposalId(null);
    }
  }

  async function handleIndexingAction(
    proposal: LearningProposal,
    action: "retry-indexing" | "reindex",
  ) {
    setError(null);
    setSuccess(null);
    setPendingProposalId(proposal.id);
    setPendingIndexingAction(action);

    const isReindex = action === "reindex";

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposal.id}/${action}`,
        {
          method: "POST",
          headers: {
            Accept: "application/json",
            "X-CSRF-Token": csrfToken,
            "If-Match": `"${proposal.version}"`,
          },
        },
      );

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            (isReindex
              ? "Unable to re-index this learning. Please try again."
              : "Unable to retry indexing. Please try again."),
        );
      }

      setSuccess(
        isReindex
          ? "Re-indexing queued with the currently configured embedding model."
          : "Indexing retry queued.",
      );
      router.refresh();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : isReindex
            ? "Unable to re-index this learning. Check your connection and try again."
            : "Unable to retry indexing. Check your connection and try again.",
      );
    } finally {
      setPendingProposalId(null);
      setPendingIndexingAction(null);
    }
  }

  async function handleSupersede(proposal: LearningProposal) {
    const replacementLearningId = (replacementIds[proposal.id] ?? "").trim();
    const note = (supersedeComments[proposal.id] ?? "").trim();

    setError(null);
    setSuccess(null);

    if (!replacementLearningId) {
      setError("Select an approved, indexed replacement learning first.");
      return;
    }

    if (!note) {
      setError("Supersession comments are required.");
      return;
    }

    if (note.length > 5000) {
      setError("Supersession comments must be 5000 characters or fewer.");
      return;
    }

    setPendingProposalId(proposal.id);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposal.id}/supersede`,
        {
          method: "POST",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
            "If-Match": `"${proposal.version}"`,
          },
          body: JSON.stringify({
            replacementLearningId,
            comments: note,
          }),
        },
      );

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            "Unable to supersede this learning. Please try again.",
        );
      }

      setSupersedeComments((current) => ({ ...current, [proposal.id]: "" }));
      setReplacementIds((current) => ({ ...current, [proposal.id]: "" }));
      setSuccess("Learning superseded by the selected replacement.");
      router.refresh();
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to supersede this learning. Check your connection and try again.",
      );
    } finally {
      setPendingProposalId(null);
    }
  }

  return (
    <section
      aria-labelledby="learning-proposals-heading"
      className="mt-12 max-w-4xl border-t border-border pt-8"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-3">
        <div>
          <h2
            id="learning-proposals-heading"
            className="text-lg font-semibold tracking-tight"
          >
            Learning proposals
          </h2>
          <p className="mt-2 text-sm leading-6 text-secondary">
            Review verified solutions before they become reusable project
            knowledge.
          </p>
        </div>

        <p className="text-sm text-muted">
          {(totalCount ?? proposals.length)}{" "}
          {(totalCount ?? proposals.length) === 1 ? "proposal" : "proposals"}
        </p>
      </div>

      {error ? (
        <div
          role="alert"
          className="mt-5 rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
        >
          {error}
        </div>
      ) : null}

      {success ? (
        <div
          role="status"
          className="mt-5 rounded-lg border border-primary/30 bg-primary/10 px-4 py-3 text-sm text-primary"
        >
          {success}
        </div>
      ) : null}

      {proposals.length === 0 ? (
        <p className="mt-5 rounded-lg border border-dashed border-border px-5 py-8 text-center text-sm text-secondary">
          No learning proposals have been created for this project yet.
          Proposals can be captured from verified resolutions.
        </p>
      ) : (
        <ul className="mt-5 space-y-5">
          {proposals.map((proposal) => {
            const canSubmitProposal =
              projectActive &&
              proposal.lifecycleStatus === "DRAFT" &&
              proposal.proposerId === currentUserId;

            const canEditProposal =
              projectActive &&
              (proposal.lifecycleStatus === "DRAFT" ||
                proposal.lifecycleStatus === "CHANGES_REQUESTED") &&
              proposal.proposerId === currentUserId;

            const canReviewProposal =
              canReview &&
              projectActive &&
              proposal.lifecycleStatus === "PENDING_REVIEW" &&
              proposal.proposerId !== currentUserId;

            const canRevokeProposal =
              canReview &&
              projectActive &&
              proposal.lifecycleStatus === "APPROVED";

            const replacementPool = eligibleReplacements ?? proposals;
            const replacementCandidates = replacementPool.filter(
              (candidate) =>
                candidate.id !== proposal.id &&
                candidate.lifecycleStatus === "APPROVED" &&
                candidate.indexingStatus === "INDEXED" &&
                !candidate.supersededByLearningId &&
                !candidate.supersedesLearningId,
            );

            const canSupersedeProposal =
              canReview &&
              projectActive &&
              proposal.lifecycleStatus === "APPROVED" &&
              !proposal.supersededByLearningId &&
              replacementCandidates.length > 0;

            const canRetryIndexing =
              canReview &&
              projectActive &&
              proposal.lifecycleStatus === "APPROVED" &&
              !proposal.supersededByLearningId &&
              proposal.indexingStatus === "FAILED";

            const canReindex =
              canReview &&
              projectActive &&
              proposal.lifecycleStatus === "APPROVED" &&
              !proposal.supersededByLearningId &&
              (proposal.indexingStatus === "INDEXED" ||
                proposal.indexingStatus === "FAILED");

            const isEditing = editingProposalId === proposal.id && editDraft !== null;

            const isSubmitting = pendingProposalId === proposal.id;
            const anotherReviewIsSubmitting =
              pendingProposalId !== null && !isSubmitting;

            return (
              <li
                key={proposal.id}
                className="rounded-xl border border-border bg-surface p-5 sm:p-6"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h3 className="text-base font-semibold leading-6">
                      {proposal.problem}
                    </h3>
                    <p className="mt-2 text-sm text-secondary">
                      {proposal.component}
                    </p>
                  </div>

                  <div className="flex flex-wrap gap-2">
                    <span
                      className={`rounded-full border px-3 py-1 text-xs font-medium ${lifecycleClasses(proposal.lifecycleStatus)}`}
                    >
                      {statusLabel(proposal.lifecycleStatus)}
                    </span>
                    <span
                      className={`rounded-full border px-3 py-1 text-xs font-medium ${indexingClasses(proposal.indexingStatus)}`}
                    >
                      {statusLabel(proposal.indexingStatus)}
                    </span>
                  </div>
                </div>

                <div className="mt-5 space-y-4 text-sm">
                  <div>
                    <h4 className="font-semibold">Symptoms</h4>
                    <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                      {proposal.symptoms}
                    </p>
                  </div>

                  <div>
                    <h4 className="font-semibold">Root cause</h4>
                    <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                      {proposal.rootCause}
                    </p>
                  </div>

                  <div>
                    <h4 className="font-semibold">Resolution steps</h4>
                    <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                      {proposal.resolutionSteps}
                    </p>
                  </div>

                  {proposal.preconditions ? (
                    <div>
                      <h4 className="font-semibold">Preconditions</h4>
                      <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                        {proposal.preconditions}
                      </p>
                    </div>
                  ) : null}

                  <div>
                    <h4 className="font-semibold">Verification</h4>
                    <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                      {proposal.verification}
                    </p>
                  </div>

                  {proposal.limitations ? (
                    <div>
                      <h4 className="font-semibold">Limitations</h4>
                      <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                        {proposal.limitations}
                      </p>
                    </div>
                  ) : null}

                  {proposal.rollback ? (
                    <div>
                      <h4 className="font-semibold">Rollback</h4>
                      <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                        {proposal.rollback}
                      </p>
                    </div>
                  ) : null}

                  {proposal.affectedVersions.length > 0 ? (
                    <div>
                      <h4 className="font-semibold">Affected versions</h4>
                      <p className="mt-1 text-secondary">
                        {proposal.affectedVersions.join(", ")}
                      </p>
                    </div>
                  ) : null}

                  {proposal.tags.length > 0 ? (
                    <div className="flex flex-wrap gap-2">
                      {proposal.tags.map((tag) => (
                        <span
                          key={tag}
                          className="rounded-md border border-border px-2 py-1 text-xs text-secondary"
                        >
                          {tag}
                        </span>
                      ))}
                    </div>
                  ) : null}
                </div>

                <div className="mt-5 flex flex-wrap items-center gap-x-4 gap-y-2 border-t border-border pt-4 text-xs text-muted">
                  <span>Revision {proposal.revision}</span>
                  <span>Version {proposal.version}</span>
                  <span>Updated {formatDate(proposal.updatedAt)}</span>
                  <span>{indexingDescription(proposal.indexingStatus)}</span>
                  {proposal.supersedesLearningId ? (
                    <span className="font-mono">
                      Supersedes {proposal.supersedesLearningId}
                    </span>
                  ) : null}
                  {proposal.supersededByLearningId ? (
                    <span className="font-mono">
                      Superseded by {proposal.supersededByLearningId}
                    </span>
                  ) : null}
                </div>

                {canEditProposal ? (
                  <div className="mt-5 border-t border-border pt-5">
                    {!isEditing ? (
                      <button
                        type="button"
                        onClick={() => {
                          setError(null);
                          setSuccess(null);
                          setEditingProposalId(proposal.id);
                          setEditDraft(toEditableDraft(proposal));
                        }}
                        disabled={isSubmitting || anotherReviewIsSubmitting}
                        className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        Edit proposal
                      </button>
                    ) : (
                      <div className="space-y-4">
                        <h4 className="text-sm font-semibold">
                          Edit proposal
                        </h4>
                        <div className="grid gap-4 sm:grid-cols-2">
                          <div>
                            <label
                              htmlFor={`edit-problem-${proposal.id}`}
                              className="mb-1 block text-xs font-medium"
                            >
                              Problem
                            </label>
                            <textarea
                              id={`edit-problem-${proposal.id}`}
                              rows={2}
                              value={editDraft.problem}
                              onChange={(event) =>
                                setEditDraft({ ...editDraft, problem: event.target.value })
                              }
                              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                            />
                          </div>
                          <div>
                            <label
                              htmlFor={`edit-component-${proposal.id}`}
                              className="mb-1 block text-xs font-medium"
                            >
                              Component
                            </label>
                            <input
                              id={`edit-component-${proposal.id}`}
                              maxLength={150}
                              value={editDraft.component}
                              onChange={(event) =>
                                setEditDraft({ ...editDraft, component: event.target.value })
                              }
                              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                            />
                          </div>
                        </div>
                        <div>
                          <label
                            htmlFor={`edit-symptoms-${proposal.id}`}
                            className="mb-1 block text-xs font-medium"
                          >
                            Symptoms
                          </label>
                          <textarea
                            id={`edit-symptoms-${proposal.id}`}
                            rows={2}
                            value={editDraft.symptoms}
                            onChange={(event) =>
                              setEditDraft({ ...editDraft, symptoms: event.target.value })
                            }
                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                          />
                        </div>
                        <div>
                          <label
                            htmlFor={`edit-root-cause-${proposal.id}`}
                            className="mb-1 block text-xs font-medium"
                          >
                            Root cause
                          </label>
                          <textarea
                            id={`edit-root-cause-${proposal.id}`}
                            rows={2}
                            value={editDraft.rootCause}
                            onChange={(event) =>
                              setEditDraft({ ...editDraft, rootCause: event.target.value })
                            }
                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                          />
                        </div>
                        <div>
                          <label
                            htmlFor={`edit-steps-${proposal.id}`}
                            className="mb-1 block text-xs font-medium"
                          >
                            Resolution steps
                          </label>
                          <textarea
                            id={`edit-steps-${proposal.id}`}
                            rows={3}
                            value={editDraft.resolutionSteps}
                            onChange={(event) =>
                              setEditDraft({
                                ...editDraft,
                                resolutionSteps: event.target.value,
                              })
                            }
                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                          />
                        </div>
                        <div>
                          <label
                            htmlFor={`edit-verification-${proposal.id}`}
                            className="mb-1 block text-xs font-medium"
                          >
                            Verification
                          </label>
                          <textarea
                            id={`edit-verification-${proposal.id}`}
                            rows={2}
                            value={editDraft.verification}
                            onChange={(event) =>
                              setEditDraft({
                                ...editDraft,
                                verification: event.target.value,
                              })
                            }
                            className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                          />
                        </div>
                        <div className="grid gap-4 sm:grid-cols-2">
                          <div>
                            <label
                              htmlFor={`edit-versions-${proposal.id}`}
                              className="mb-1 block text-xs font-medium"
                            >
                              Affected versions (comma-separated)
                            </label>
                            <input
                              id={`edit-versions-${proposal.id}`}
                              value={editDraft.affectedVersions}
                              onChange={(event) =>
                                setEditDraft({
                                  ...editDraft,
                                  affectedVersions: event.target.value,
                                })
                              }
                              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                            />
                          </div>
                          <div>
                            <label
                              htmlFor={`edit-tags-${proposal.id}`}
                              className="mb-1 block text-xs font-medium"
                            >
                              Tags (comma-separated)
                            </label>
                            <input
                              id={`edit-tags-${proposal.id}`}
                              value={editDraft.tags}
                              onChange={(event) =>
                                setEditDraft({ ...editDraft, tags: event.target.value })
                              }
                              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                            />
                          </div>
                        </div>
                        <div className="flex flex-wrap gap-3">
                          <button
                            type="button"
                            onClick={() => handleSaveEdit(proposal)}
                            disabled={isSubmitting || anotherReviewIsSubmitting}
                            className="rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
                          >
                            {isSubmitting ? "Saving..." : "Save changes"}
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setEditingProposalId(null);
                              setEditDraft(null);
                            }}
                            disabled={isSubmitting}
                            className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:opacity-60"
                          >
                            Cancel
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                ) : null}

                {canSubmitProposal ? (
                  <div className="mt-5 border-t border-border pt-5">
                    <button
                      type="button"
                      onClick={() => handleSubmit(proposal)}
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {isSubmitting ? "Submitting..." : "Submit for review"}
                    </button>

                    <p className="mt-2 text-xs text-muted">
                      Submit this draft for review. It will only become
                      available for retrieval after a reviewer approves it
                      and indexing completes.
                    </p>
                  </div>
                ) : null}

                {canReviewProposal ? (
                  <div className="mt-5 border-t border-border pt-5">
                    <h4 className="text-sm font-semibold">Review this proposal</h4>
                    <label
                      htmlFor={`review-comments-${proposal.id}`}
                      className="mb-2 mt-3 block text-sm font-medium"
                    >
                      Review comments
                    </label>
                    <textarea
                      id={`review-comments-${proposal.id}`}
                      rows={3}
                      maxLength={5000}
                      required
                      value={comments[proposal.id] ?? ""}
                      onChange={(event) =>
                        setComments((current) => ({
                          ...current,
                          [proposal.id]: event.target.value,
                        }))
                      }
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60"
                      placeholder="Explain your decision and any relevant feedback."
                    />

                    <div className="mt-3 flex flex-wrap gap-3">
                      <button
                        type="button"
                        onClick={() => handleReview(proposal, "approve")}
                        disabled={isSubmitting || anotherReviewIsSubmitting}
                        className="rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        {isSubmitting ? "Submitting..." : "Approve"}
                      </button>

                      <button
                        type="button"
                        onClick={() => handleReview(proposal, "request-changes")}
                        disabled={isSubmitting || anotherReviewIsSubmitting}
                        className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        Request changes
                      </button>

                      <button
                        type="button"
                        onClick={() => handleReview(proposal, "reject")}
                        disabled={isSubmitting || anotherReviewIsSubmitting}
                        className="rounded-lg border border-error/30 px-4 py-2.5 text-sm font-medium text-error hover:bg-error/10 disabled:cursor-not-allowed disabled:opacity-60"
                      >
                        Reject
                      </button>
                    </div>
                  </div>
                ) : null}

                {proposal.lifecycleStatus === "APPROVED" ? (
                  <p className="mt-4 text-sm text-secondary">
                    {proposal.indexingStatus === "INDEXED"
                      ? "This approved learning is indexed and available for retrieval."
                      : "This proposal is approved. It will become available for normal retrieval after indexing completes."}
                  </p>
                ) : null}

                {canRetryIndexing || canReindex ? (
                  <div className="mt-5 border-t border-border pt-5">
                    <div className="flex flex-wrap items-center gap-3">
                      {canRetryIndexing ? (
                        <button
                          type="button"
                          onClick={() =>
                            handleIndexingAction(proposal, "retry-indexing")
                          }
                          disabled={isSubmitting || anotherReviewIsSubmitting}
                          className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {isSubmitting &&
                          pendingIndexingAction === "retry-indexing"
                            ? "Retrying..."
                            : "Retry indexing"}
                        </button>
                      ) : null}

                      {canReindex ? (
                        <button
                          type="button"
                          onClick={() =>
                            handleIndexingAction(proposal, "reindex")
                          }
                          disabled={isSubmitting || anotherReviewIsSubmitting}
                          className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
                        >
                          {isSubmitting && pendingIndexingAction === "reindex"
                            ? "Re-indexing..."
                            : "Re-index"}
                        </button>
                      ) : null}
                    </div>
                    {canReindex ? (
                      <p className="mt-2 text-xs text-muted">
                        Re-queues this learning for embedding with the currently
                        configured model.
                      </p>
                    ) : null}
                  </div>
                ) : null}

                {canSupersedeProposal ? (
                  <div className="mt-5 border-t border-border pt-5">
                    <h4 className="text-sm font-semibold">Supersede learning</h4>
                    <p className="mt-1 text-xs text-muted">
                      Select an approved, indexed replacement from this project.
                      This learning will be marked superseded and removed from
                      retrieval immediately.
                    </p>
                    <label
                      htmlFor={`supersede-replacement-${proposal.id}`}
                      className="mb-2 mt-3 block text-sm font-medium"
                    >
                      Replacement learning
                    </label>
                    <select
                      id={`supersede-replacement-${proposal.id}`}
                      value={replacementIds[proposal.id] ?? ""}
                      onChange={(event) =>
                        setReplacementIds((current) => ({
                          ...current,
                          [proposal.id]: event.target.value,
                        }))
                      }
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      <option value="">Choose a replacement learning</option>
                      {replacementCandidates.map((candidate) => (
                        <option key={candidate.id} value={candidate.id}>
                          {candidate.problem} ({candidate.component} · rev{" "}
                          {candidate.revision})
                        </option>
                      ))}
                    </select>
                    <label
                      htmlFor={`supersede-comments-${proposal.id}`}
                      className="mb-2 mt-3 block text-sm font-medium"
                    >
                      Supersession comments
                    </label>
                    <textarea
                      id={`supersede-comments-${proposal.id}`}
                      rows={2}
                      maxLength={5000}
                      value={supersedeComments[proposal.id] ?? ""}
                      onChange={(event) =>
                        setSupersedeComments((current) => ({
                          ...current,
                          [proposal.id]: event.target.value,
                        }))
                      }
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60"
                      placeholder="Explain why the selected learning replaces this one."
                    />
                    <button
                      type="button"
                      onClick={() => handleSupersede(proposal)}
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="mt-3 rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {isSubmitting ? "Superseding..." : "Supersede"}
                    </button>
                  </div>
                ) : null}

                {canRevokeProposal ? (
                  <div className="mt-5 border-t border-border pt-5">
                    <h4 className="text-sm font-semibold">Revoke learning</h4>
                    <label
                      htmlFor={`revoke-reason-${proposal.id}`}
                      className="mb-2 mt-3 block text-sm font-medium"
                    >
                      Revocation reason
                    </label>
                    <textarea
                      id={`revoke-reason-${proposal.id}`}
                      rows={2}
                      maxLength={5000}
                      value={comments[proposal.id] ?? ""}
                      onChange={(event) =>
                        setComments((current) => ({
                          ...current,
                          [proposal.id]: event.target.value,
                        }))
                      }
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60"
                      placeholder="Explain why this approved learning should be removed from retrieval."
                    />
                    <button
                      type="button"
                      onClick={() => handleReview(proposal, "revoke")}
                      disabled={isSubmitting || anotherReviewIsSubmitting}
                      className="mt-3 rounded-lg border border-error/30 px-4 py-2.5 text-sm font-medium text-error hover:bg-error/10 disabled:cursor-not-allowed disabled:opacity-60"
                    >
                      {isSubmitting ? "Revoking..." : "Revoke"}
                    </button>
                  </div>
                ) : null}
              </li>
            );
          })}
        </ul>
      )}

      {pagination}

      {canReview &&
      projectActive &&
      reviewableProposals.length === 0 &&
      proposals.length > 0 ? (
        <p className="mt-5 text-sm text-muted">
          There are no proposals awaiting your review.
        </p>
      ) : null}
    </section>
  );
}
