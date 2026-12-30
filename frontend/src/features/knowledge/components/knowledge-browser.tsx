"use client";

import { FormEvent, useEffect, useState } from "react";
import { authFetch } from "@/features/auth/auth-fetch";

interface KnowledgeSearchResult {
  id: string;
  revision: number;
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
  indexedAt: string;
}

interface KnowledgePage {
  content: KnowledgeSearchResult[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
  empty: boolean;
  numberOfElements: number;
}

interface LearningDetail extends KnowledgeSearchResult {
  lifecycleStatus: string;
  indexingStatus: string;
  provenance: {
    proposerId: string;
    approvedBy: string | null;
    approvedAt: string | null;
    sourceIssue: {
      id: string;
      title: string;
      component: string | null;
      affectedVersion: string | null;
    };
    sourceResolution: {
      id: string;
      authorId: string;
      changeSummary: string;
      status: string;
    };
    verifications: {
      verifierId: string;
      method: string;
      outcome: string;
      verifiedAt: string;
    }[];
    reviews: {
      reviewerId: string;
      action: string;
      comments: string;
      proposalRevision: number;
      createdAt: string;
    }[];
  };
}

interface KnowledgeBrowserProps {
  organizationId: string;
  projectId: string;
}

interface SearchFilters {
  q: string;
  component: string;
  tag: string;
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

function formatDate(value: string | null | undefined): string {
  if (!value) return "Not available";

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? "Unknown date"
    : date.toLocaleString();
}

function statusLabel(value: string): string {
  return value.replaceAll("_", " ").toLowerCase();
}

function DetailField({
  label,
  value,
}: {
  label: string;
  value: string | null | undefined;
}) {
  if (!value) return null;

  return (
    <div>
      <h4 className="font-semibold">{label}</h4>
      <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
        {value}
      </p>
    </div>
  );
}

export function KnowledgeBrowser({
  organizationId,
  projectId,
}: KnowledgeBrowserProps) {
  const [query, setQuery] = useState("");
  const [componentFilter, setComponentFilter] = useState("");
  const [tagFilter, setTagFilter] = useState("");

  const [filters, setFilters] = useState<SearchFilters>({
    q: "",
    component: "",
    tag: "",
  });

  const [page, setPage] = useState(0);
  const [results, setResults] = useState<KnowledgePage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedLearningId, setSelectedLearningId] = useState<string | null>(
    null,
  );
  const [detail, setDetail] = useState<LearningDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const baseUrl =
    `/api/organizations/${organizationId}/projects/${projectId}/learnings`;

  useEffect(() => {
    const controller = new AbortController();

    async function loadKnowledge() {
      setLoading(true);
      setError(null);

      const params = new URLSearchParams({
        page: String(page),
        size: "10",
      });

      if (filters.q) params.set("q", filters.q);
      if (filters.component) params.set("component", filters.component);
      if (filters.tag) params.set("tag", filters.tag);

      try {
        const response = await authFetch(`${baseUrl}?${params.toString()}`, {
          method: "GET",
          credentials: "same-origin",
          cache: "no-store",
          headers: { Accept: "application/json" },
          signal: controller.signal,
        });

        if (!response.ok) {
          let responseBody: unknown = null;

          try {
            responseBody = await response.json();
          } catch {
            // Use the fallback message below.
          }

          throw new Error(
            responseErrorMessage(responseBody) ??
              "Unable to load project knowledge. Please try again.",
          );
        }

        const data = (await response.json()) as KnowledgePage;
        setResults(data);
      } catch (requestError) {
        if (
          requestError instanceof Error &&
          requestError.name === "AbortError"
        ) {
          return;
        }

        setError(
          requestError instanceof Error
            ? requestError.message
            : "Unable to load project knowledge. Check your connection.",
        );
        setResults(null);
      } finally {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      }
    }

    void loadKnowledge();

    return () => controller.abort();
  }, [baseUrl, filters, page]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setSelectedLearningId(null);
    setDetail(null);
    setDetailError(null);
    setPage(0);
    setFilters({
      q: query.trim(),
      component: componentFilter.trim(),
      tag: tagFilter.trim(),
    });
  }

  function clearFilters() {
    setQuery("");
    setComponentFilter("");
    setTagFilter("");
    setFilters({ q: "", component: "", tag: "" });
    setPage(0);
    setSelectedLearningId(null);
    setDetail(null);
    setDetailError(null);
  }

  async function openDetail(learningId: string) {
    if (selectedLearningId === learningId && detail) {
      setSelectedLearningId(null);
      setDetail(null);
      setDetailError(null);
      return;
    }

    setSelectedLearningId(learningId);
    setDetail(null);
    setDetailError(null);
    setDetailLoading(true);

    try {
      const response = await authFetch(`${baseUrl}/${learningId}`, {
        method: "GET",
        credentials: "same-origin",
        cache: "no-store",
        headers: { Accept: "application/json" },
      });

      if (!response.ok) {
        let responseBody: unknown = null;

        try {
          responseBody = await response.json();
        } catch {
          // Use the fallback message below.
        }

        throw new Error(
          responseErrorMessage(responseBody) ??
            "Unable to load this knowledge entry.",
        );
      }

      const data = (await response.json()) as LearningDetail;
      setDetail(data);
    } catch (requestError) {
      setDetailError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to load knowledge details.",
      );
    } finally {
      setDetailLoading(false);
    }
  }

  return (
    <section
      aria-labelledby="knowledge-browser-heading"
      className="mt-12 max-w-4xl border-t border-border pt-8"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-3">
        <div>
          <h2
            id="knowledge-browser-heading"
            className="text-lg font-semibold tracking-tight"
          >
            Project knowledge
          </h2>
          <p className="mt-2 text-sm leading-6 text-secondary">
            Find approved, indexed solutions captured from verified
            engineering work.
          </p>
        </div>

        <p className="text-sm text-muted">
          {results
            ? `${results.totalElements} ${results.totalElements === 1 ? "entry" : "entries"}`
            : "Knowledge library"}
        </p>
      </div>

      <form
        onSubmit={handleSearch}
        className="mt-6 rounded-xl border border-border bg-surface p-5 sm:p-6"
      >
        <div>
          <label
            htmlFor="knowledge-query"
            className="block text-sm font-medium"
          >
            Search knowledge
          </label>
          <input
            id="knowledge-query"
            type="search"
            maxLength={500}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Describe the problem or error you encountered"
            className="mt-2 w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
          />
          <p className="mt-2 text-xs text-muted">
            Searches using semantic and keyword matching, automatically
            falling back to keyword search when embeddings are unavailable.
          </p>
        </div>

        <div className="mt-5 grid gap-4 sm:grid-cols-2">
          <div>
            <label
              htmlFor="knowledge-component"
              className="block text-sm font-medium"
            >
              Component
            </label>
            <input
              id="knowledge-component"
              type="text"
              maxLength={150}
              value={componentFilter}
              onChange={(event) => setComponentFilter(event.target.value)}
              placeholder="e.g. authentication"
              className="mt-2 w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            />
          </div>

          <div>
            <label
              htmlFor="knowledge-tag"
              className="block text-sm font-medium"
            >
              Tag
            </label>
            <input
              id="knowledge-tag"
              type="text"
              maxLength={50}
              value={tagFilter}
              onChange={(event) => setTagFilter(event.target.value)}
              placeholder="e.g. spring-security"
              className="mt-2 w-full rounded-lg border border-border bg-background px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            />
          </div>
        </div>

        <div className="mt-5 flex flex-wrap gap-3">
          <button
            type="submit"
            disabled={loading}
            className="rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
          >
            Search
          </button>

          <button
            type="button"
            onClick={clearFilters}
            disabled={loading && !filters.q && !filters.component && !filters.tag}
            className="rounded-lg border border-border px-4 py-2.5 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-60"
          >
            Browse all
          </button>
        </div>
      </form>

      {error ? (
        <div
          role="alert"
          className="mt-5 rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
        >
          {error}
        </div>
      ) : null}

      {loading ? (
        <p role="status" className="mt-6 text-sm text-secondary">
          Loading project knowledge...
        </p>
      ) : null}

      {!loading && !error && results?.empty ? (
        <p className="mt-5 rounded-lg border border-dashed border-border px-5 py-8 text-center text-sm text-secondary">
          {filters.q || filters.component || filters.tag
            ? "No knowledge entries match these search filters."
            : "No approved and indexed knowledge is available in this project yet. Verify a resolution, create a learning proposal, and have it approved to begin building this library."}
        </p>
      ) : null}

      {!loading && !error && results && !results.empty ? (
        <>
          <ul className="mt-5 divide-y divide-border border-y border-border">
            {results.content.map((learning) => {
              const isSelected = selectedLearningId === learning.id;

              return (
                <li key={learning.id} className="py-5">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0">
                      <h3 className="text-base font-semibold leading-6">
                        {learning.problem}
                      </h3>
                      <p className="mt-2 text-sm text-secondary">
                        {learning.component}
                      </p>
                    </div>

                    <span className="rounded-full border border-primary/30 bg-primary/10 px-3 py-1 text-xs font-medium text-primary">
                      Indexed
                    </span>
                  </div>

                  <div className="mt-4 space-y-3 text-sm">
                    <div>
                      <h4 className="font-semibold">Symptoms</h4>
                      <p className="mt-1 line-clamp-3 whitespace-pre-wrap leading-6 text-secondary">
                        {learning.symptoms}
                      </p>
                    </div>

                    <div>
                      <h4 className="font-semibold">Root cause</h4>
                      <p className="mt-1 line-clamp-3 whitespace-pre-wrap leading-6 text-secondary">
                        {learning.rootCause}
                      </p>
                    </div>

                    {learning.tags.length > 0 ? (
                      <div className="flex flex-wrap gap-2">
                        {learning.tags.map((tag) => (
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

                  <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4">
                    <p className="text-xs text-muted">
                      Revision {learning.revision} · Indexed{" "}
                      {formatDate(learning.indexedAt)}
                    </p>

                    <button
                      type="button"
                      aria-expanded={isSelected}
                      onClick={() => void openDetail(learning.id)}
                      className="rounded-lg border border-border px-3 py-2 text-sm font-medium hover:bg-background"
                    >
                      {isSelected ? "Close details" : "View details"}
                    </button>
                  </div>

                  {isSelected ? (
                    <div className="mt-5 rounded-lg border border-border bg-surface p-5">
                      {detailLoading ? (
                        <p role="status" className="text-sm text-secondary">
                          Loading knowledge details...
                        </p>
                      ) : null}

                      {detailError ? (
                        <p role="alert" className="text-sm text-error">
                          {detailError}
                        </p>
                      ) : null}

                      {detail ? (
                        <div className="space-y-5 text-sm">
                          <div>
                            <h4 className="font-semibold">Knowledge details</h4>
                            <div className="mt-3 space-y-4">
                              <DetailField label="Problem" value={detail.problem} />
                              <DetailField label="Symptoms" value={detail.symptoms} />
                              <DetailField label="Root cause" value={detail.rootCause} />
                              <DetailField
                                label="Resolution steps"
                                value={detail.resolutionSteps}
                              />
                              <DetailField
                                label="Preconditions"
                                value={detail.preconditions}
                              />
                              <DetailField
                                label="Verification"
                                value={detail.verification}
                              />
                              <DetailField
                                label="Limitations"
                                value={detail.limitations}
                              />
                              <DetailField label="Rollback" value={detail.rollback} />
                            </div>
                          </div>

                          {detail.affectedVersions.length > 0 ? (
                            <div>
                              <h4 className="font-semibold">Affected versions</h4>
                              <p className="mt-1 text-secondary">
                                {detail.affectedVersions.join(", ")}
                              </p>
                            </div>
                          ) : null}

                          <div>
                            <h4 className="font-semibold">Lifecycle</h4>
                            <p className="mt-1 text-secondary">
                              {statusLabel(detail.lifecycleStatus)} ·{" "}
                              {statusLabel(detail.indexingStatus)} · Revision{" "}
                              {detail.revision}
                            </p>
                          </div>

                          <div className="border-t border-border pt-5">
                            <h4 className="font-semibold">Source issue</h4>
                            <p className="mt-1 font-medium">
                              {detail.provenance.sourceIssue.title}
                            </p>
                            <p className="mt-1 text-secondary">
                              {detail.provenance.sourceIssue.component ?? "No component"}
                              {" · "}
                              {detail.provenance.sourceIssue.affectedVersion ??
                                "Version not specified"}
                            </p>
                          </div>

                          <div>
                            <h4 className="font-semibold">Source resolution</h4>
                            <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                              {detail.provenance.sourceResolution.changeSummary}
                            </p>
                            <p className="mt-1 text-xs text-muted">
                              Status:{" "}
                              {statusLabel(detail.provenance.sourceResolution.status)}
                            </p>
                          </div>

                          <div>
                            <h4 className="font-semibold">Verification history</h4>
                            {detail.provenance.verifications.length === 0 ? (
                              <p className="mt-1 text-secondary">
                                No verification records.
                              </p>
                            ) : (
                              <ul className="mt-2 space-y-3">
                                {detail.provenance.verifications.map(
                                  (verification, index) => (
                                    <li
                                      key={`${verification.verifiedAt}-${index}`}
                                      className="rounded-md border border-border p-3"
                                    >
                                      <p className="font-medium">
                                        {statusLabel(verification.outcome)}
                                      </p>
                                      <p className="mt-1 text-secondary">
                                        {verification.method}
                                      </p>
                                      <p className="mt-1 text-xs text-muted">
                                        {formatDate(verification.verifiedAt)}
                                      </p>
                                    </li>
                                  ),
                                )}
                              </ul>
                            )}
                          </div>

                          <div>
                            <h4 className="font-semibold">Review history</h4>
                            {detail.provenance.reviews.length === 0 ? (
                              <p className="mt-1 text-secondary">
                                No review records.
                              </p>
                            ) : (
                              <ul className="mt-2 space-y-3">
                                {detail.provenance.reviews.map((review, index) => (
                                  <li
                                    key={`${review.createdAt}-${index}`}
                                    className="rounded-md border border-border p-3"
                                  >
                                    <p className="font-medium">
                                      {statusLabel(review.action)}
                                    </p>
                                    <p className="mt-1 whitespace-pre-wrap leading-6 text-secondary">
                                      {review.comments}
                                    </p>
                                    <p className="mt-1 text-xs text-muted">
                                      Revision {review.proposalRevision} ·{" "}
                                      {formatDate(review.createdAt)}
                                    </p>
                                  </li>
                                ))}
                              </ul>
                            )}
                          </div>

                          <div className="border-t border-border pt-4 text-xs text-muted">
                            Approved {formatDate(detail.provenance.approvedAt)}
                            {" · "}
                            Indexed {formatDate(detail.indexedAt)}
                          </div>
                        </div>
                      ) : null}
                    </div>
                  ) : null}
                </li>
              );
            })}
          </ul>

          <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
            <p className="text-sm text-secondary">
              Page {results.number + 1} of {results.totalPages}
            </p>

            <div className="flex gap-2">
              <button
                type="button"
                disabled={results.first || loading}
                onClick={() => setPage((current) => Math.max(0, current - 1))}
                className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-50"
              >
                Previous
              </button>

              <button
                type="button"
                disabled={results.last || loading}
                onClick={() => setPage((current) => current + 1)}
                className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background disabled:cursor-not-allowed disabled:opacity-50"
              >
                Next
              </button>
            </div>
          </div>
        </>
      ) : null}
    </section>
  );
}
