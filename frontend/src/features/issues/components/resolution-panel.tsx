"use client";

import { useCallback, useEffect, useState } from "react";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";
import {
  CreateLearningProposalForm,
  type LearningProposal,
} from "@/features/learning-proposals/components/create-learning-proposal-form";
import {
  isResolution,
  isVerification,
  type Resolution,
  type ResolutionStatus,
  type Verification,
  type VerificationOutcome,
} from "@/features/issues/resolution-types";
import {
  DEFAULT_PAGE_SIZE,
  isPageResponse,
  type PageResponse,
} from "@/lib/pagination";

interface ResolutionPanelProps {
  organizationId: string;
  projectId: string;
  issueId: string;
  currentUserId: string;
  canReview: boolean;
  canProposeLearning: boolean;
  disabled: boolean;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

async function apiRequest<T>(
  url: string,
  method: "GET" | "POST",
  body?: Record<string, unknown>,
): Promise<T> {
  const headers = new Headers();

  if (body) {
    headers.set("Content-Type", "application/json");
  }

  if (method === "POST") {
    headers.set("X-CSRF-Token", await getCsrfToken());
  }

  let response: Response;

  try {
    response = await authFetch(url, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
      credentials: "same-origin",
      cache: "no-store",
    });
  } catch {
    throw new Error("Unable to reach the application. Please try again.");
  }

  if (!response.ok) {
    let message = "The request could not be completed.";

    try {
      const error: unknown = await response.json();

      if (
        isRecord(error) &&
        typeof error.message === "string"
      ) {
        message = error.message;
      }
    } catch {
      // Keep the fallback message.
    }

    throw new Error(message);
  }

  try {
    return (await response.json()) as T;
  } catch {
    throw new Error("The server returned an invalid response.");
  }
}

function statusLabel(status: ResolutionStatus): string {
  return status.replaceAll("_", " ").toLowerCase();
}

function formatDate(value: string): string {
  return new Date(value).toLocaleString();
}

function statusClasses(status: ResolutionStatus): string {
  if (status === "VERIFIED") {
    return "border-primary/30 bg-primary/10 text-primary";
  }

  if (status === "VERIFICATION_FAILED") {
    return "border-error/30 bg-error/10 text-error";
  }

  return "border-border bg-background text-secondary";
}

function ErrorMessage({ message }: { message: string }) {
  return (
    <div
      role="alert"
      className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
    >
      {message}
    </div>
  );
}

export function ResolutionPanel({
  organizationId,
  projectId,
  issueId,
  currentUserId,
  canReview,
  canProposeLearning,
  disabled,
}: ResolutionPanelProps) {
  const baseUrl =
    `/api/organizations/${organizationId}` +
    `/projects/${projectId}/issues/${issueId}/resolutions`;

  const [resolutions, setResolutions] = useState<Resolution[]>([]);
  const [page, setPage] = useState(0);
  const [pageInfo, setPageInfo] = useState<PageResponse<Resolution> | null>(
    null,
  );
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [changeSummary, setChangeSummary] = useState("");
  const [resolutionSteps, setResolutionSteps] = useState("");

  const [verificationTarget, setVerificationTarget] =
    useState<string | null>(null);
  const [verificationMethod, setVerificationMethod] =
    useState("AUTOMATED_TEST");
  const [verificationOutcome, setVerificationOutcome] =
    useState<VerificationOutcome>("SUCCESS");
  const [evidenceSummary, setEvidenceSummary] = useState("");
  const [evidenceReference, setEvidenceReference] = useState("");

  const [histories, setHistories] = useState<
    Record<string, Verification[]>
  >({});
  const [expandedHistory, setExpandedHistory] = useState<string | null>(
    null,
  );
  const [historyLoading, setHistoryLoading] = useState<string | null>(null);

  const [proposalTarget, setProposalTarget] = useState<string | null>(null);
  const [createdProposals, setCreatedProposals] = useState<
    Record<string, LearningProposal>
  >({});

  const loadResolutions = useCallback(
    async (targetPage: number = page) => {
      setLoading(true);

      try {
        const data = await apiRequest<unknown>(
          `${baseUrl}?page=${targetPage}&size=${DEFAULT_PAGE_SIZE}`,
          "GET",
        );

        if (!isPageResponse(data, isResolution)) {
          throw new Error("The server returned invalid resolution data.");
        }

        setResolutions(data.content);
        setPageInfo(data);
        setError(null);
      } catch (cause) {
        setError(
          cause instanceof Error
            ? cause.message
            : "Unable to load resolutions.",
        );
      } finally {
        setLoading(false);
      }
    },
    [baseUrl, page],
  );

  useEffect(() => {
    let cancelled = false;

    async function loadResolutionsForPage() {
      setLoading(true);

      try {
        const data = await apiRequest<unknown>(
          `${baseUrl}?page=${page}&size=${DEFAULT_PAGE_SIZE}`,
          "GET",
        );

        if (!isPageResponse(data, isResolution)) {
          throw new Error("The server returned invalid resolution data.");
        }

        if (!cancelled) {
          setResolutions(data.content);
          setPageInfo(data);
          setError(null);
        }
      } catch (cause) {
        if (!cancelled) {
          setError(
            cause instanceof Error
              ? cause.message
              : "Unable to load resolutions.",
          );
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void loadResolutionsForPage();

    return () => {
      cancelled = true;
    };
  }, [baseUrl, page]);

  async function handleCreate(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    if (!changeSummary.trim() || !resolutionSteps.trim()) {
      setError("Provide both a change summary and resolution steps.");
      return;
    }

    setSubmitting(true);

    try {
      const result = await apiRequest<unknown>(baseUrl, "POST", {
        changeSummary: changeSummary.trim(),
        resolutionSteps: resolutionSteps.trim(),
      });

      if (!isResolution(result)) {
        throw new Error("The server returned invalid resolution data.");
      }

      setChangeSummary("");
      setResolutionSteps("");

      if (page !== 0) {
        setPage(0);
      } else {
        await loadResolutions(0);
      }
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : "Unable to record the resolution.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  async function submitForVerification(resolutionId: string) {
    setError(null);
    setSubmitting(true);

    try {
      const result = await apiRequest<unknown>(
        `${baseUrl}/${resolutionId}/submit-for-verification`,
        "POST",
      );

      if (!isResolution(result)) {
        throw new Error("The server returned invalid resolution data.");
      }

      setResolutions((current) =>
        current.map((item) => item.id === result.id ? result : item),
      );
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : "Unable to submit the resolution.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  async function submitVerification(
    event: React.FormEvent<HTMLFormElement>,
  ) {
    event.preventDefault();

    if (!verificationTarget) return;

    if (!verificationMethod.trim() || !evidenceSummary.trim()) {
      setError("Provide a verification method and evidence summary.");
      return;
    }

    setError(null);
    setSubmitting(true);

    try {
      const result = await apiRequest<unknown>(
        `${baseUrl}/${verificationTarget}/verifications`,
        "POST",
        {
          method: verificationMethod.trim(),
          outcome: verificationOutcome,
          evidenceSummary: evidenceSummary.trim(),
          evidenceReference: evidenceReference.trim() || null,
        },
      );

      if (!isResolution(result)) {
        throw new Error("The server returned invalid resolution data.");
      }

      setResolutions((current) =>
        current.map((item) => item.id === result.id ? result : item),
      );
      setVerificationTarget(null);
      setEvidenceSummary("");
      setEvidenceReference("");
      setExpandedHistory(result.id);

      try {
        const updatedHistory = await apiRequest<unknown>(
          `${baseUrl}/${result.id}/verifications`,
          "GET",
        );

        if (
          !Array.isArray(updatedHistory) ||
          !updatedHistory.every(isVerification)
        ) {
          throw new Error("The server returned invalid verification history.");
        }

        setHistories((current) => ({
          ...current,
          [result.id]: updatedHistory,
        }));
      } catch (historyError) {
        setError(
          historyError instanceof Error
            ? `Verification was saved, but its history could not be refreshed: ${historyError.message}`
            : "Verification was saved, but its history could not be refreshed.",
        );
      }
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : "Unable to record verification.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  async function toggleHistory(resolutionId: string) {
    if (expandedHistory === resolutionId) {
      setExpandedHistory(null);
      return;
    }

    setExpandedHistory(resolutionId);

    if (histories[resolutionId]) return;

    setHistoryLoading(resolutionId);

    try {
      const data = await apiRequest<unknown>(
        `${baseUrl}/${resolutionId}/verifications`,
        "GET",
      );

      if (!Array.isArray(data) || !data.every(isVerification)) {
        throw new Error("The server returned invalid verification history.");
      }

      setHistories((current) => ({
        ...current,
        [resolutionId]: data,
      }));
    } catch (cause) {
      setError(
        cause instanceof Error
          ? cause.message
          : "Unable to load verification history.",
      );
      setExpandedHistory(null);
    } finally {
      setHistoryLoading(null);
    }
  }

  return (
    <section
      aria-labelledby="resolution-heading"
      className="mt-12 border-t border-border pt-8"
    >
      <div>
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
          Resolution workflow
        </p>
        <h2
          id="resolution-heading"
          className="mt-2 text-xl font-semibold tracking-tight"
        >
          Resolutions and verification
        </h2>
        <p className="mt-2 max-w-2xl text-sm leading-6 text-secondary">
          Record what changed, submit it for verification, and preserve
          the evidence behind the outcome.
        </p>
      </div>

      {error && (
        <div className="mt-5">
          <ErrorMessage message={error} />
        </div>
      )}

      {!disabled && (
        <form
          onSubmit={handleCreate}
          className="mt-6 space-y-4 rounded-xl border border-border bg-surface p-5"
        >
          <h3 className="font-semibold">Record a resolution</h3>

          <div>
            <label
              htmlFor="resolution-summary"
              className="mb-2 block text-sm font-medium"
            >
              Change summary
            </label>
            <textarea
              id="resolution-summary"
              value={changeSummary}
              onChange={(event) => setChangeSummary(event.target.value)}
              required
              rows={2}
              maxLength={5000}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
              placeholder="What was changed to address this issue?"
            />
          </div>

          <div>
            <label
              htmlFor="resolution-steps"
              className="mb-2 block text-sm font-medium"
            >
              Resolution steps
            </label>
            <textarea
              id="resolution-steps"
              value={resolutionSteps}
              onChange={(event) => setResolutionSteps(event.target.value)}
              required
              rows={4}
              maxLength={10000}
              className="w-full rounded-lg border border-border bg-background px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
              placeholder="Describe the steps taken to resolve the issue."
            />
          </div>

          <button
            type="submit"
            disabled={submitting}
            className="rounded-lg bg-primary px-4 py-2.5 text-sm font-medium text-primary-foreground disabled:cursor-not-allowed disabled:opacity-60"
          >
            {submitting ? "Saving..." : "Record resolution"}
          </button>
        </form>
      )}

      {disabled && (
        <p className="mt-5 rounded-lg border border-border bg-background px-4 py-3 text-sm text-secondary">
          This project is archived. Resolution actions are unavailable.
        </p>
      )}

      <div className="mt-8">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex flex-wrap items-baseline gap-3">
            <h3 className="font-semibold">Resolution history</h3>
            {pageInfo ? (
              <span className="text-sm text-muted">
                {pageInfo.totalElements}{" "}
                {pageInfo.totalElements === 1 ? "resolution" : "resolutions"}
              </span>
            ) : null}
          </div>
          <button
            type="button"
            onClick={() => void loadResolutions(page)}
            disabled={loading}
            className="text-sm font-medium text-primary hover:underline disabled:opacity-50"
          >
            Refresh
          </button>
        </div>

        {loading && (
          <p className="mt-4 text-sm text-secondary" role="status">
            Loading resolutions...
          </p>
        )}

        {!loading && resolutions.length === 0 && (
          <p className="mt-4 rounded-lg border border-border bg-background p-4 text-sm text-secondary">
            No resolutions have been recorded for this issue yet.
          </p>
        )}

        <div className="mt-4 space-y-4">
          {resolutions.map((resolution) => {
            const canSubmit =
              !disabled &&
              (resolution.status === "RECORDED" ||
                resolution.status === "VERIFICATION_FAILED");

            const canVerify =
              !disabled &&
              canReview &&
              currentUserId !== resolution.authorId &&
              resolution.status === "PENDING_VERIFICATION";

            const canCreateLearning =
              !disabled &&
              canProposeLearning &&
              resolution.status === "VERIFIED" &&
              !createdProposals[resolution.id];

            return (
              <article
                key={resolution.id}
                className="rounded-xl border border-border bg-surface p-5"
              >
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <span
                    className={`rounded-full border px-3 py-1 text-xs font-medium ${statusClasses(resolution.status)}`}
                  >
                    {statusLabel(resolution.status)}
                  </span>
                  <time
                    dateTime={resolution.createdAt}
                    className="text-xs text-muted"
                  >
                    {formatDate(resolution.createdAt)}
                  </time>
                </div>

                <h4 className="mt-4 text-base font-semibold">
                  {resolution.changeSummary}
                </h4>
                <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-secondary">
                  {resolution.resolutionSteps}
                </p>

                <p className="mt-3 font-mono text-xs text-muted">
                  Author: {resolution.authorId}
                </p>

                <div className="mt-5 flex flex-wrap gap-3">
                  {canSubmit && (
                    <button
                      type="button"
                      disabled={submitting}
                      onClick={() =>
                        void submitForVerification(resolution.id)
                      }
                      className="rounded-lg border border-border px-3 py-2 text-sm font-medium hover:bg-background disabled:opacity-50"
                    >
                      Submit for verification
                    </button>
                  )}

                  {canVerify && (
                    <button
                      type="button"
                      onClick={() => {
                        setVerificationTarget(resolution.id);
                        setError(null);
                      }}
                      className="rounded-lg bg-primary px-3 py-2 text-sm font-medium text-primary-foreground"
                    >
                      Record verification
                    </button>
                  )}

                  {canCreateLearning && (
                    <button
                      type="button"
                      onClick={() => {
                        setProposalTarget(resolution.id);
                        setError(null);
                      }}
                      className="rounded-lg bg-primary px-3 py-2 text-sm font-medium text-primary-foreground"
                    >
                      Capture as learning
                    </button>
                  )}

                  <button
                    type="button"
                    onClick={() => void toggleHistory(resolution.id)}
                    className="rounded-lg border border-border px-3 py-2 text-sm font-medium hover:bg-background"
                  >
                    {expandedHistory === resolution.id
                      ? "Hide verification history"
                      : "View verification history"}
                  </button>
                </div>

                {proposalTarget === resolution.id && (
                  <CreateLearningProposalForm
                    organizationId={organizationId}
                    projectId={projectId}
                    sourceResolutionId={resolution.id}
                    initialResolutionSteps={resolution.resolutionSteps}
                    onCancel={() => setProposalTarget(null)}
                    onCreated={(proposal) => {
                      setCreatedProposals((current) => ({
                        ...current,
                        [resolution.id]: proposal,
                      }));
                      setProposalTarget(null);
                    }}
                  />
                )}

                {createdProposals[resolution.id] && (
                  <div className="mt-5 rounded-lg border border-border bg-background p-4">
                    <h5 className="text-sm font-semibold">
                      Learning proposal created
                    </h5>
                    <p className="mt-2 text-sm text-secondary">
                      Lifecycle: {createdProposals[resolution.id].lifecycleStatus.replaceAll("_", " ")}
                    </p>
                    <p className="mt-1 text-sm text-secondary">
                      Indexing: {createdProposals[resolution.id].indexingStatus.replaceAll("_", " ")}
                    </p>
                    <p className="mt-2 break-all font-mono text-xs text-muted">
                      Proposal ID: {createdProposals[resolution.id].id}
                    </p>
                  </div>
                )}

                {verificationTarget === resolution.id && (
                  <form
                    onSubmit={submitVerification}
                    className="mt-5 space-y-4 rounded-lg border border-border bg-background p-4"
                  >
                    <h5 className="font-semibold">Record verification</h5>

                    <div>
                      <label
                        htmlFor={`verification-method-${resolution.id}`}
                        className="mb-2 block text-sm font-medium"
                      >
                        Verification method
                      </label>
                      <input
                        id={`verification-method-${resolution.id}`}
                        value={verificationMethod}
                        onChange={(event) =>
                          setVerificationMethod(event.target.value)
                        }
                        required
                        maxLength={80}
                        className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`verification-outcome-${resolution.id}`}
                        className="mb-2 block text-sm font-medium"
                      >
                        Outcome
                      </label>
                      <select
                        id={`verification-outcome-${resolution.id}`}
                        value={verificationOutcome}
                        onChange={(event) =>
                          setVerificationOutcome(
                            event.target.value as VerificationOutcome,
                          )
                        }
                        className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                      >
                        <option value="SUCCESS">Success</option>
                        <option value="FAILURE">Failure</option>
                      </select>
                    </div>

                    <div>
                      <label
                        htmlFor={`verification-evidence-${resolution.id}`}
                        className="mb-2 block text-sm font-medium"
                      >
                        Evidence summary
                      </label>
                      <textarea
                        id={`verification-evidence-${resolution.id}`}
                        value={evidenceSummary}
                        onChange={(event) =>
                          setEvidenceSummary(event.target.value)
                        }
                        required
                        rows={3}
                        className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                        placeholder="What test or observation supports this outcome?"
                      />
                    </div>

                    <div>
                      <label
                        htmlFor={`verification-reference-${resolution.id}`}
                        className="mb-2 block text-sm font-medium"
                      >
                        Evidence reference (optional)
                      </label>
                      <input
                        id={`verification-reference-${resolution.id}`}
                        value={evidenceReference}
                        onChange={(event) =>
                          setEvidenceReference(event.target.value)
                        }
                        maxLength={1000}
                        className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-focus"
                        placeholder="CI run, test report, ticket, or commit reference"
                      />
                    </div>

                    <div className="flex flex-wrap gap-3">
                      <button
                        type="submit"
                        disabled={submitting}
                        className="rounded-lg bg-primary px-4 py-2 text-sm font-medium text-primary-foreground disabled:opacity-50"
                      >
                        {submitting ? "Submitting..." : "Save verification"}
                      </button>
                      <button
                        type="button"
                        onClick={() => setVerificationTarget(null)}
                        className="rounded-lg border border-border px-4 py-2 text-sm font-medium"
                      >
                        Cancel
                      </button>
                    </div>
                  </form>
                )}

                {expandedHistory === resolution.id && (
                  <div className="mt-5 border-t border-border pt-4">
                    <h5 className="text-sm font-semibold">
                      Verification records
                    </h5>

                    {historyLoading === resolution.id && (
                      <p className="mt-3 text-sm text-secondary" role="status">
                        Loading verification history...
                      </p>
                    )}

                    {historyLoading !== resolution.id &&
                      (histories[resolution.id] ?? []).length === 0 && (
                        <p className="mt-3 text-sm text-secondary">
                          No verification records yet.
                        </p>
                      )}

                    <div className="mt-3 space-y-3">
                      {(histories[resolution.id] ?? []).map((verification) => (
                        <div
                          key={verification.id}
                          className="rounded-lg border border-border bg-background p-4"
                        >
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <span
                              className={`text-sm font-semibold ${
                                verification.outcome === "SUCCESS"
                                  ? "text-primary"
                                  : "text-error"
                              }`}
                            >
                              {verification.outcome}
                            </span>
                            <time
                              dateTime={verification.verifiedAt}
                              className="text-xs text-muted"
                            >
                              {formatDate(verification.verifiedAt)}
                            </time>
                          </div>
                          <p className="mt-2 text-sm text-foreground">
                            {verification.evidenceSummary}
                          </p>
                          <p className="mt-2 text-xs text-secondary">
                            Method: {verification.method}
                          </p>
                          {verification.evidenceReference && (
                            <p className="mt-1 break-all font-mono text-xs text-muted">
                              Reference: {verification.evidenceReference}
                            </p>
                          )}
                          <p className="mt-2 font-mono text-xs text-muted">
                            Verified by: {verification.verifierId}
                          </p>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </article>
            );
          })}
        </div>

        {pageInfo && pageInfo.totalPages > 1 ? (
          <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm text-secondary">
              Page {pageInfo.number + 1} of {pageInfo.totalPages}
            </p>

            <div className="flex gap-2">
              <button
                type="button"
                disabled={pageInfo.first || loading}
                onClick={() => setPage((current) => Math.max(0, current - 1))}
                className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-50"
              >
                Previous
              </button>

              <button
                type="button"
                disabled={pageInfo.last || loading}
                onClick={() => setPage((current) => current + 1)}
                className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-50"
              >
                Next
              </button>
            </div>
          </div>
        ) : null}
      </div>
    </section>
  );
}
