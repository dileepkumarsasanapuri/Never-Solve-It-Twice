"use client";

import { useState, type FormEvent } from "react";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";

export interface LearningProposal {
  id: string;
  sourceResolutionId: string;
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
}

interface ApiErrorResponse {
  code: string;
  message: string;
  fieldErrors?: Record<string, string>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isProposal(value: unknown): value is LearningProposal {
  if (!isRecord(value)) return false;

  return (
    typeof value.id === "string" &&
    typeof value.sourceResolutionId === "string" &&
    typeof value.problem === "string" &&
    typeof value.symptoms === "string" &&
    typeof value.component === "string" &&
    typeof value.rootCause === "string" &&
    typeof value.resolutionSteps === "string" &&
    (typeof value.preconditions === "string" || value.preconditions === null) &&
    Array.isArray(value.affectedVersions) &&
    value.affectedVersions.every((item) => typeof item === "string") &&
    typeof value.verification === "string" &&
    (typeof value.limitations === "string" || value.limitations === null) &&
    (typeof value.rollback === "string" || value.rollback === null) &&
    Array.isArray(value.tags) &&
    value.tags.every((item) => typeof item === "string") &&
    typeof value.lifecycleStatus === "string" &&
    typeof value.indexingStatus === "string" &&
    typeof value.revision === "number" &&
    typeof value.version === "number"
  );
}

function isApiErrorResponse(value: unknown): value is ApiErrorResponse {
  return (
    isRecord(value) &&
    typeof value.code === "string" &&
    typeof value.message === "string"
  );
}

export function CreateLearningProposalForm({
  organizationId,
  projectId,
  sourceResolutionId,
  initialResolutionSteps,
  onCancel,
  onCreated,
}: {
  organizationId: string;
  projectId: string;
  sourceResolutionId: string;
  initialResolutionSteps: string;
  onCancel: () => void;
  onCreated: (proposal: LearningProposal) => void;
}) {
  const [problem, setProblem] = useState("");
  const [symptoms, setSymptoms] = useState("");
  const [component, setComponent] = useState("");
  const [rootCause, setRootCause] = useState("");
  const [resolutionSteps, setResolutionSteps] = useState(initialResolutionSteps);
  const [preconditions, setPreconditions] = useState("");
  const [affectedVersions, setAffectedVersions] = useState("");
  const [verification, setVerification] = useState("");
  const [limitations, setLimitations] = useState("");
  const [rollback, setRollback] = useState("");
  const [tags, setTags] = useState("");
  const [error, setError] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);

  const inputClassName =
    "w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60";

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");

    const normalized = {
      problem: problem.trim(),
      symptoms: symptoms.trim(),
      component: component.trim(),
      rootCause: rootCause.trim(),
      resolutionSteps: resolutionSteps.trim(),
      preconditions: preconditions.trim() || null,
      affectedVersions: affectedVersions
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
      verification: verification.trim(),
      limitations: limitations.trim() || null,
      rollback: rollback.trim() || null,
      tags: tags
        .split(",")
        .map((item) => item.trim())
        .filter(Boolean),
    };

    if (
      !normalized.problem ||
      !normalized.symptoms ||
      !normalized.component ||
      normalized.component.length > 150 ||
      !normalized.rootCause ||
      !normalized.resolutionSteps ||
      !normalized.verification
    ) {
      setError(
        "Complete all required fields. Component must be 150 characters or fewer.",
      );
      return;
    }

    if (normalized.affectedVersions.some((item) => item.length > 150)) {
      setError("Each affected version must be 150 characters or fewer.");
      return;
    }

    if (normalized.tags.some((item) => item.length > 50)) {
      setError("Each tag must be 50 characters or fewer.");
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/learning-proposals`,
        {
          method: "POST",
          credentials: "same-origin",
          cache: "no-store",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
          },
          body: JSON.stringify({
            sourceResolutionId,
            ...normalized,
          }),
        },
      );

      let responseBody: unknown;

      try {
        responseBody = await response.json();
      } catch {
        responseBody = null;
      }

      if (!response.ok) {
        setError(
          isApiErrorResponse(responseBody)
            ? responseBody.message
            : "Unable to create the learning proposal. Please try again.",
        );
        return;
      }

      if (!isProposal(responseBody)) {
        setError("The server returned an unexpected proposal response.");
        return;
      }

      onCreated(responseBody);
    } catch {
      setError(
        "Unable to complete the request. Check your connection and try again.",
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  function field(
    id: string,
    label: string,
    value: string,
    onChange: (value: string) => void,
    placeholder: string,
    required = false,
    maxLength?: number,
  ) {
    return (
      <div>
        <label htmlFor={id} className="mb-2 block text-sm font-medium">
          {label}
          {!required ? (
            <span className="font-normal text-muted"> (optional)</span>
          ) : null}
        </label>
        <textarea
          id={id}
          required={required}
          maxLength={maxLength}
          rows={3}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          className={inputClassName}
          placeholder={placeholder}
          disabled={isSubmitting}
        />
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit} className="mt-5 space-y-5 rounded-xl border border-border bg-background p-5">
      <div>
        <h4 className="font-semibold">Capture verified learning</h4>
        <p className="mt-1 text-sm text-secondary">
          Record the reusable problem, cause and resolution. This proposal
          will enter the review process as a draft.
        </p>
      </div>

      <div className="rounded-lg border border-border bg-surface px-3 py-2">
        <p className="text-xs text-muted">Source resolution</p>
        <p className="break-all font-mono text-xs">{sourceResolutionId}</p>
      </div>

      {field("learning-problem", "Problem", problem, setProblem, "What problem does this learning address?", true)}
      {field("learning-symptoms", "Symptoms", symptoms, setSymptoms, "What observable symptoms indicate this problem?", true)}

      <div>
        <label htmlFor="learning-component" className="mb-2 block text-sm font-medium">
          Component
        </label>
        <input
          id="learning-component"
          required
          maxLength={150}
          value={component}
          onChange={(event) => setComponent(event.target.value)}
          className={inputClassName}
          placeholder="e.g. payment-service"
          disabled={isSubmitting}
        />
      </div>

      {field("learning-root-cause", "Root cause", rootCause, setRootCause, "What was the underlying cause?", true)}
      {field("learning-resolution-steps", "Resolution steps", resolutionSteps, setResolutionSteps, "Describe the steps that resolved the problem.", true)}
      {field("learning-preconditions", "Preconditions", preconditions, setPreconditions, "What must be true before applying this resolution?")}
      <div>
        <label htmlFor="learning-versions" className="mb-2 block text-sm font-medium">
          Affected versions <span className="font-normal text-muted">(optional, comma-separated)</span>
        </label>
        <input
          id="learning-versions"
          value={affectedVersions}
          onChange={(event) => setAffectedVersions(event.target.value)}
          className={inputClassName}
          placeholder="e.g. 2.4.1, 2.4.2"
          disabled={isSubmitting}
        />
      </div>
      {field("learning-verification", "Verification", verification, setVerification, "How was the resolution verified?", true)}
      {field("learning-limitations", "Limitations", limitations, setLimitations, "When might this learning not apply?")}
      {field("learning-rollback", "Rollback", rollback, setRollback, "How can the change be safely reversed?")}

      <div>
        <label htmlFor="learning-tags" className="mb-2 block text-sm font-medium">
          Tags <span className="font-normal text-muted">(optional, comma-separated)</span>
        </label>
        <input
          id="learning-tags"
          value={tags}
          onChange={(event) => setTags(event.target.value)}
          className={inputClassName}
          placeholder="e.g. database, connection-pool, timeout"
          disabled={isSubmitting}
        />
      </div>

      {error ? (
        <div role="alert" className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error">
          {error}
        </div>
      ) : null}

      <div className="flex flex-wrap gap-3">
        <button
          type="submit"
          disabled={isSubmitting}
          className="rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-60"
        >
          {isSubmitting ? "Creating proposal..." : "Create draft proposal"}
        </button>
        <button
          type="button"
          onClick={onCancel}
          disabled={isSubmitting}
          className="rounded-lg border border-border px-5 py-3 text-sm font-medium hover:bg-surface disabled:opacity-60"
        >
          Cancel
        </button>
      </div>
    </form>
  );
}
