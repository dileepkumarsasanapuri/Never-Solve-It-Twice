"use client";

import { useCallback, useEffect, useState } from "react";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";

type AnalysisStatus = "QUEUED" | "PROCESSING" | "COMPLETED" | "FAILED";

type RetrievalMode = "HYBRID" | "LEXICAL";

type Applicability =
  | "SUPPORTING"
  | "RELATED"
  | "UNKNOWN"
  | "NOT_APPLICABLE";

interface IssueAnalysis {
  id: string;
  organizationId: string;
  projectId: string;
  issueId: string;
  requestedBy: string;
  status: AnalysisStatus;
  attemptNumber: number;
  provider: string | null;
  model: string | null;
  result: string | null;
  errorCode: string | null;
  errorMessage: string | null;
  startedAt: string | null;
  completedAt: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

interface AnalysisResult {
  summary: string;
  probableRootCause: string;
  contributingFactors: string[];
  investigationSteps: string[];
  suggestedFixes: string[];
  confidence: number;
}

interface InvestigationEvidence {
  learningId: string;
  revision: number;
  applicability: Applicability;
  applicabilityReason: string;
  problem: string;
  symptoms: string | null;
  component: string | null;
  rootCause: string | null;
  resolutionSteps: string | null;
  preconditions: string | null;
  affectedVersions: string[];
  verification: string | null;
  limitations: string | null;
  rollback: string | null;
  tags: string[];
}

interface InvestigationReport {
  schemaVersion: number;
  analysis: AnalysisResult;
  retrievalMode: RetrievalMode;
  evidence: InvestigationEvidence[];
}

interface ApiErrorResponse {
  code: string;
  message: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isStringArray(value: unknown): value is string[] {
  return Array.isArray(value) &&
    value.every((item) => typeof item === "string");
}

function isNullableString(value: unknown): value is string | null {
  return value === null || typeof value === "string";
}

function isAnalysis(value: unknown): value is IssueAnalysis {
  if (!isRecord(value)) {
    return false;
  }

  return (
    typeof value.id === "string" &&
    typeof value.organizationId === "string" &&
    typeof value.projectId === "string" &&
    typeof value.issueId === "string" &&
    typeof value.requestedBy === "string" &&
    ["QUEUED", "PROCESSING", "COMPLETED", "FAILED"].includes(
      String(value.status),
    ) &&
    typeof value.attemptNumber === "number" &&
    isNullableString(value.provider) &&
    isNullableString(value.model) &&
    isNullableString(value.result) &&
    isNullableString(value.errorCode) &&
    isNullableString(value.errorMessage) &&
    isNullableString(value.startedAt) &&
    isNullableString(value.completedAt) &&
    typeof value.version === "number" &&
    typeof value.createdAt === "string" &&
    typeof value.updatedAt === "string"
  );
}

function isEvidence(value: unknown): value is InvestigationEvidence {
  if (!isRecord(value)) {
    return false;
  }

  return (
    typeof value.learningId === "string" &&
    typeof value.revision === "number" &&
    ["SUPPORTING", "RELATED", "UNKNOWN", "NOT_APPLICABLE"].includes(
      String(value.applicability),
    ) &&
    typeof value.applicabilityReason === "string" &&
    typeof value.problem === "string" &&
    isNullableString(value.symptoms) &&
    isNullableString(value.component) &&
    isNullableString(value.rootCause) &&
    isNullableString(value.resolutionSteps) &&
    isNullableString(value.preconditions) &&
    isStringArray(value.affectedVersions) &&
    isNullableString(value.verification) &&
    isNullableString(value.limitations) &&
    isNullableString(value.rollback) &&
    isStringArray(value.tags)
  );
}

function isInvestigationReport(
  value: unknown,
): value is InvestigationReport {
  if (!isRecord(value) || !isRecord(value.analysis)) {
    return false;
  }

  const analysis = value.analysis;

  return (
    typeof value.schemaVersion === "number" &&
    (value.retrievalMode === "HYBRID" ||
      value.retrievalMode === "LEXICAL") &&
    typeof analysis.summary === "string" &&
    typeof analysis.probableRootCause === "string" &&
    isStringArray(analysis.contributingFactors) &&
    isStringArray(analysis.investigationSteps) &&
    isStringArray(analysis.suggestedFixes) &&
    typeof analysis.confidence === "number" &&
    Number.isFinite(analysis.confidence) &&
    analysis.confidence >= 0 &&
    analysis.confidence <= 1 &&
    Array.isArray(value.evidence) &&
    value.evidence.every(isEvidence)
  );
}

function parseReport(result: string | null): InvestigationReport | null {
  if (!result) {
    return null;
  }

  try {
    const parsed: unknown = JSON.parse(result);

    return isInvestigationReport(parsed) ? parsed : null;
  } catch {
    return null;
  }
}

function isApiErrorResponse(value: unknown): value is ApiErrorResponse {
  return (
    isRecord(value) &&
    typeof value.code === "string" &&
    typeof value.message === "string"
  );
}

async function readError(response: Response): Promise<string> {
  try {
    const body: unknown = await response.json();

    if (isApiErrorResponse(body)) {
      return body.message;
    }
  } catch {
    // Use the fallback below for non-JSON responses.
  }

  return "The request could not be completed. Please try again.";
}

function formatDate(value: string): string {
  return new Date(value).toLocaleString();
}

function formatLabel(value: string): string {
  return value.replaceAll("_", " ").toLowerCase();
}

function Metadata({
  label,
  value,
}: {
  label: string;
  value: string | null;
}) {
  if (!value) {
    return null;
  }

  return (
    <div>
      <dt className="text-xs font-medium uppercase tracking-wide text-muted">
        {label}
      </dt>
      <dd className="mt-1 break-words text-sm text-secondary">{value}</dd>
    </div>
  );
}

function BulletList({
  title,
  items,
}: {
  title: string;
  items: string[];
}) {
  if (items.length === 0) {
    return null;
  }

  return (
    <div>
      <h4 className="text-sm font-semibold text-foreground">{title}</h4>
      <ul className="mt-3 list-disc space-y-2 pl-5 text-sm leading-6 text-secondary">
        {items.map((item, index) => (
          <li key={`${index}-${item}`}>{item}</li>
        ))}
      </ul>
    </div>
  );
}

function EvidenceItem({ item }: { item: InvestigationEvidence }) {
  return (
    <details className="border-t border-border py-4 first:border-t-0">
      <summary className="cursor-pointer list-none">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <span className="text-sm font-medium text-foreground">
            {item.problem}
          </span>
          <span className="rounded-full border border-border px-2.5 py-1 text-xs text-secondary">
            {formatLabel(item.applicability)}
          </span>
        </div>
        <p className="mt-2 text-xs text-muted">
          Revision {item.revision} · {item.learningId}
        </p>
      </summary>

      <div className="mt-4 space-y-4">
        <p className="text-sm leading-6 text-secondary">
          {item.applicabilityReason}
        </p>

        {item.symptoms ? (
          <div>
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted">
              Symptoms
            </h4>
            <p className="mt-1 whitespace-pre-wrap text-sm text-secondary">
              {item.symptoms}
            </p>
          </div>
        ) : null}

        {item.rootCause ? (
          <div>
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted">
              Recorded root cause
            </h4>
            <p className="mt-1 whitespace-pre-wrap text-sm text-secondary">
              {item.rootCause}
            </p>
          </div>
        ) : null}

        {item.resolutionSteps ? (
          <div>
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted">
              Resolution steps
            </h4>
            <p className="mt-1 whitespace-pre-wrap text-sm text-secondary">
              {item.resolutionSteps}
            </p>
          </div>
        ) : null}

        {item.preconditions ? (
          <Metadata label="Preconditions" value={item.preconditions} />
        ) : null}

        {item.verification ? (
          <Metadata label="Verification" value={item.verification} />
        ) : null}

        {item.affectedVersions.length > 0 ? (
          <Metadata
            label="Affected versions"
            value={item.affectedVersions.join(", ")}
          />
        ) : null}

        {item.limitations ? (
          <Metadata label="Limitations" value={item.limitations} />
        ) : null}

        {item.rollback ? (
          <Metadata label="Rollback" value={item.rollback} />
        ) : null}

        {item.component ? (
          <Metadata label="Component" value={item.component} />
        ) : null}

        {item.tags.length > 0 ? (
          <Metadata label="Tags" value={item.tags.join(", ")} />
        ) : null}
      </div>
    </details>
  );
}

function InvestigationReportView({
  report,
}: {
  report: InvestigationReport;
}) {
  const { analysis } = report;

  return (
    <div className="mt-6 space-y-8">
      <section>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="text-base font-semibold text-foreground">
            Investigation findings
          </h3>
          <span className="text-sm text-secondary">
            Confidence: {Math.round(analysis.confidence * 100)}%
          </span>
        </div>

        <div
          className="mt-3 h-2 overflow-hidden rounded-full bg-border"
          role="progressbar"
          aria-label="Analysis confidence"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round(analysis.confidence * 100)}
        >
          <div
            className="h-full rounded-full bg-primary"
            style={{ width: `${analysis.confidence * 100}%` }}
          />
        </div>

        <p className="mt-5 text-sm leading-7 text-secondary">
          {analysis.summary}
        </p>
      </section>

      <section className="border-l-2 border-primary pl-4">
        <h3 className="text-sm font-semibold text-foreground">
          Probable root cause
        </h3>
        <p className="mt-2 whitespace-pre-wrap text-sm leading-7 text-secondary">
          {analysis.probableRootCause}
        </p>
      </section>

      <div className="grid gap-8 md:grid-cols-2">
        <BulletList
          title="Contributing factors"
          items={analysis.contributingFactors}
        />
        <BulletList
          title="Investigation steps"
          items={analysis.investigationSteps}
        />
      </div>

      <BulletList
        title="Suggested fixes"
        items={analysis.suggestedFixes}
      />

      <section className="border-t border-border pt-6">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-base font-semibold text-foreground">
            Supporting knowledge
          </h3>
          <span className="text-xs text-muted">
            {formatLabel(report.retrievalMode)} retrieval · {report.evidence.length}{" "}
            {report.evidence.length === 1 ? "record" : "records"}
          </span>
        </div>

        {report.evidence.length > 0 ? (
          <div className="mt-4">
            {report.evidence.map((item) => (
              <EvidenceItem
                key={`${item.learningId}-${item.revision}`}
                item={item}
              />
            ))}
          </div>
        ) : (
          <p className="mt-3 text-sm leading-6 text-secondary">
            No existing approved knowledge records were retrieved for this
            investigation. The findings are based on the issue details provided.
          </p>
        )}
      </section>
    </div>
  );
}

export function InvestigationPanel({
  organizationId,
  projectId,
  issueId,
  disabled = false,
}: {
  organizationId: string;
  projectId: string;
  issueId: string;
  disabled?: boolean;
}) {
  const [analyses, setAnalyses] = useState<IssueAnalysis[]>([]);
  const [activeAnalysisId, setActiveAnalysisId] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isStarting, setIsStarting] = useState(false);
  const [error, setError] = useState("");
  const [pollingError, setPollingError] = useState("");

  const historyUrl =
    `/api/organizations/${organizationId}/projects/${projectId}` +
    `/issues/${issueId}/analyses`;

  const analysisUrl = useCallback(
    (analysisId: string) => `${historyUrl}/${analysisId}`,
    [historyUrl],
  );

  const updateAnalysis = useCallback((analysis: IssueAnalysis) => {
    setAnalyses((current) => {
      const exists = current.some((item) => item.id === analysis.id);

      const updated = exists
        ? current.map((item) => item.id === analysis.id ? analysis : item)
        : [analysis, ...current];

      return updated.sort(
        (left, right) => right.attemptNumber - left.attemptNumber,
      );
    });

    if (analysis.status === "QUEUED" || analysis.status === "PROCESSING") {
      setActiveAnalysisId(analysis.id);
    } else {
      setActiveAnalysisId((current) =>
        current === analysis.id ? null : current,
      );
    }
  }, []);

  useEffect(() => {
    let cancelled = false;

    async function loadHistory() {
      setIsLoading(true);
      setError("");

      try {
        const response = await authFetch(historyUrl, {
          method: "GET",
          credentials: "same-origin",
          cache: "no-store",
          headers: { Accept: "application/json" },
        });

        if (!response.ok) {
          throw new Error(await readError(response));
        }

        const body: unknown = await response.json();

        if (!Array.isArray(body) || !body.every(isAnalysis)) {
          throw new Error("The server returned an invalid investigation history.");
        }

        if (cancelled) {
          return;
        }

        setAnalyses(body);

        const active = body.find(
          (item) => item.status === "QUEUED" || item.status === "PROCESSING",
        );

        setActiveAnalysisId(active?.id ?? null);
      } catch (requestError) {
        if (!cancelled) {
          setError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to load investigation history.",
          );
        }
      } finally {
        if (!cancelled) {
          setIsLoading(false);
        }
      }
    }

    void loadHistory();

    return () => {
      cancelled = true;
    };
  }, [historyUrl]);

  useEffect(() => {
    if (!activeAnalysisId) {
      return;
    }

    const analysisId = activeAnalysisId;

    let cancelled = false;

    async function pollAnalysis() {
      try {
        const response = await authFetch(analysisUrl(analysisId), {
          method: "GET",
          credentials: "same-origin",
          cache: "no-store",
          headers: { Accept: "application/json" },
        });

        if (!response.ok) {
          throw new Error(await readError(response));
        }

        const body: unknown = await response.json();

        if (!isAnalysis(body)) {
          throw new Error("The server returned an invalid investigation.");
        }

        if (!cancelled) {
          setPollingError("");
          updateAnalysis(body);
        }
      } catch (requestError) {
        if (!cancelled) {
          setPollingError(
            requestError instanceof Error
              ? requestError.message
              : "Unable to refresh investigation status.",
          );
        }
      }
    }

    void pollAnalysis();

    const timer = window.setInterval(() => {
      void pollAnalysis();
    }, 2500);

    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [activeAnalysisId, analysisUrl, updateAnalysis]);

  async function startInvestigation() {
    setError("");
    setPollingError("");
    setIsStarting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(historyUrl, {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
        headers: {
          Accept: "application/json",
          "X-CSRF-Token": csrfToken,
        },
      });

      if (!response.ok) {
        throw new Error(await readError(response));
      }

      const body: unknown = await response.json();

      if (!isAnalysis(body)) {
        throw new Error("The server returned an invalid investigation response.");
      }

      updateAnalysis(body);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to start an investigation. Please try again.",
      );
    } finally {
      setIsStarting(false);
    }
  }

  const hasActiveAnalysis = activeAnalysisId !== null;
  const canStart = !disabled && !hasActiveAnalysis && !isStarting;

  return (
    <section
      aria-labelledby="investigation-heading"
      className="mt-10 border-t border-border pt-8"
    >
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-muted">
            AI-assisted investigation
          </p>
          <h2
            id="investigation-heading"
            className="mt-2 text-xl font-semibold tracking-tight text-foreground"
          >
            Investigation history
          </h2>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-secondary">
            Investigate this issue using its technical context and relevant
            approved knowledge from this project.
          </p>
        </div>

        <button
          type="button"
          onClick={startInvestigation}
          disabled={!canStart}
          className="inline-flex items-center justify-center rounded-lg bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-50"
        >
          {isStarting
            ? "Requesting..."
            : hasActiveAnalysis
              ? "Investigation in progress"
              : "Start investigation"}
        </button>
      </div>

      {disabled ? (
        <p className="mt-4 text-sm text-secondary">
          New investigations are unavailable because this project is archived.
        </p>
      ) : null}

      {error ? (
        <div
          role="alert"
          className="mt-5 rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
        >
          {error}
        </div>
      ) : null}

      {pollingError ? (
        <div
          role="status"
          className="mt-5 rounded-lg border border-border bg-surface px-4 py-3 text-sm text-secondary"
        >
          {pollingError} The panel will continue checking for updates.
        </div>
      ) : null}

      {isLoading ? (
        <p className="mt-6 text-sm text-secondary" role="status">
          Loading investigation history...
        </p>
      ) : analyses.length === 0 ? (
        <p className="mt-6 border-t border-border py-6 text-sm leading-6 text-secondary">
          No investigations have been requested for this issue yet.
        </p>
      ) : (
        <div className="mt-6">
          {analyses.map((analysis) => {
            const report =
              analysis.status === "COMPLETED"
                ? parseReport(analysis.result)
                : null;

            const isActive =
              analysis.status === "QUEUED" ||
              analysis.status === "PROCESSING";

            return (
              <article
                key={analysis.id}
                className="border-t border-border py-6 first:border-t-0"
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h3 className="font-semibold text-foreground">
                      Attempt {analysis.attemptNumber}
                    </h3>
                    <p className="mt-1 text-xs text-muted">
                      Requested {formatDate(analysis.createdAt)}
                    </p>
                  </div>

                  <span
                    className={`rounded-full border px-3 py-1 text-xs font-medium ${
                      analysis.status === "FAILED"
                        ? "border-error/30 text-error"
                        : analysis.status === "COMPLETED"
                          ? "border-primary/30 text-primary"
                          : "border-border text-secondary"
                    }`}
                  >
                    {formatLabel(analysis.status)}
                  </span>
                </div>

                {isActive ? (
                  <div
                    className="mt-5 rounded-lg border border-border bg-surface px-4 py-4"
                    role="status"
                  >
                    <p className="text-sm font-medium text-foreground">
                      {analysis.status === "QUEUED"
                        ? "Your investigation is waiting to be processed."
                        : "The investigation is being processed."}
                    </p>
                    <p className="mt-1 text-sm text-secondary">
                      This panel refreshes automatically.
                    </p>
                  </div>
                ) : null}

                {analysis.status === "FAILED" ? (
                  <div
                    className="mt-5 rounded-lg border border-error/30 bg-error/10 px-4 py-4"
                    role="alert"
                  >
                    <p className="text-sm font-medium text-error">
                      Investigation failed
                    </p>
                    <p className="mt-2 text-sm text-secondary">
                      {analysis.errorMessage ||
                        "The investigation could not be completed."}
                    </p>
                    {analysis.errorCode ? (
                      <p className="mt-2 font-mono text-xs text-muted">
                        {analysis.errorCode}
                      </p>
                    ) : null}
                  </div>
                ) : null}

                {analysis.status === "COMPLETED" ? (
                  report ? (
                    <InvestigationReportView report={report} />
                  ) : (
                    <div
                      className="mt-5 rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
                      role="alert"
                    >
                      This investigation completed, but its report could not
                      be read. The stored result may use an unsupported schema.
                    </div>
                  )
                ) : null}

                {analysis.provider || analysis.model ? (
                  <dl className="mt-5 grid gap-4 border-t border-border pt-4 sm:grid-cols-2">
                    <Metadata label="AI provider" value={analysis.provider} />
                    <Metadata label="Model" value={analysis.model} />
                  </dl>
                ) : null}

                {analysis.completedAt ? (
                  <p className="mt-4 text-xs text-muted">
                    Completed {formatDate(analysis.completedAt)}
                  </p>
                ) : null}
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
