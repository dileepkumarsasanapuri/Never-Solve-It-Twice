"use client";

import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";

interface ApiErrorResponse {
  code: string;
  message: string;
  fieldErrors?: Record<string, string>;
}

function isApiErrorResponse(value: unknown): value is ApiErrorResponse {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.code === "string" &&
    typeof candidate.message === "string" &&
    (candidate.fieldErrors === undefined ||
      (typeof candidate.fieldErrors === "object" &&
        candidate.fieldErrors !== null &&
        Object.values(candidate.fieldErrors).every(
          (item) => typeof item === "string",
        )))
  );
}

export function CreateIssueForm({
  organizationId,
  projectId,
  disabled = false,
}: {
  organizationId: string;
  projectId: string;
  disabled?: boolean;
}) {
  const router = useRouter();

  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [component, setComponent] = useState("");
  const [errorSignature, setErrorSignature] = useState("");
  const [environment, setEnvironment] = useState("");
  const [affectedVersion, setAffectedVersion] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});

    const normalizedTitle = title.trim();
    const normalizedDescription = description.trim();
    const normalizedComponent = component.trim();
    const normalizedAffectedVersion = affectedVersion.trim();

    const validationErrors: Record<string, string> = {};

    if (!normalizedTitle || normalizedTitle.length > 200) {
      validationErrors.title =
        "Enter a title between 1 and 200 characters.";
    }

    if (!normalizedDescription) {
      validationErrors.description =
        "Enter a description for this issue.";
    }

    if (normalizedComponent.length > 150) {
      validationErrors.component =
        "Component must be 150 characters or fewer.";
    }

    if (normalizedAffectedVersion.length > 150) {
      validationErrors.affectedVersion =
        "Affected version must be 150 characters or fewer.";
    }

    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors);
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/issues`,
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
            title: normalizedTitle,
            description: normalizedDescription,
            component: normalizedComponent || null,
            errorSignature: errorSignature.trim() || null,
            environment: environment.trim() || null,
            affectedVersion: normalizedAffectedVersion || null,
          }),
        },
      );

      if (!response.ok) {
        let responseBody: unknown;

        try {
          responseBody = await response.json();
        } catch {
          responseBody = null;
        }

        if (isApiErrorResponse(responseBody)) {
          setError(responseBody.message);
          setFieldErrors(responseBody.fieldErrors ?? {});
        } else {
          setError("Unable to create the issue. Please try again.");
        }

        return;
      }

      setTitle("");
      setDescription("");
      setComponent("");
      setErrorSignature("");
      setEnvironment("");
      setAffectedVersion("");

      router.refresh();
    } catch {
      setError(
        "Unable to complete the request. Check your connection and try again.",
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  const inputClassName =
    "w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60";

  const submitting = isSubmitting || disabled;

  return (
    <form onSubmit={handleSubmit} className="space-y-5">
      {error ? (
        <div
          role="alert"
          className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
        >
          {error}
        </div>
      ) : null}

      <div>
        <label htmlFor="issue-title" className="mb-2 block text-sm font-medium">
          Issue title
        </label>
        <input
          id="issue-title"
          name="title"
          required
          maxLength={200}
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          aria-invalid={Boolean(fieldErrors.title)}
          aria-describedby={fieldErrors.title ? "issue-title-error" : undefined}
          className={inputClassName}
          placeholder="e.g. Payment requests intermittently return 502"
          disabled={submitting}
        />
        {fieldErrors.title ? (
          <p id="issue-title-error" className="mt-2 text-sm text-error">
            {fieldErrors.title}
          </p>
        ) : null}
      </div>

      <div>
        <label
          htmlFor="issue-description"
          className="mb-2 block text-sm font-medium"
        >
          Description
        </label>
        <textarea
          id="issue-description"
          name="description"
          required
          rows={5}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
          aria-invalid={Boolean(fieldErrors.description)}
          aria-describedby={
            fieldErrors.description
              ? "issue-description-error"
              : undefined
          }
          className={inputClassName}
          placeholder="Describe the observed behaviour, expected behaviour, and relevant context."
          disabled={submitting}
        />
        {fieldErrors.description ? (
          <p id="issue-description-error" className="mt-2 text-sm text-error">
            {fieldErrors.description}
          </p>
        ) : null}
      </div>

      <div className="grid gap-5 sm:grid-cols-2">
        <div>
          <label
            htmlFor="issue-component"
            className="mb-2 block text-sm font-medium"
          >
            Component <span className="font-normal text-muted">(optional)</span>
          </label>
          <input
            id="issue-component"
            maxLength={150}
            value={component}
            onChange={(event) => setComponent(event.target.value)}
            aria-invalid={Boolean(fieldErrors.component)}
            className={inputClassName}
            placeholder="e.g. payment-service"
            disabled={submitting}
          />
          {fieldErrors.component ? (
            <p className="mt-2 text-sm text-error">{fieldErrors.component}</p>
          ) : null}
        </div>

        <div>
          <label
            htmlFor="issue-version"
            className="mb-2 block text-sm font-medium"
          >
            Affected version <span className="font-normal text-muted">(optional)</span>
          </label>
          <input
            id="issue-version"
            maxLength={150}
            value={affectedVersion}
            onChange={(event) => setAffectedVersion(event.target.value)}
            aria-invalid={Boolean(fieldErrors.affectedVersion)}
            className={inputClassName}
            placeholder="e.g. 2.4.1"
            disabled={submitting}
          />
          {fieldErrors.affectedVersion ? (
            <p className="mt-2 text-sm text-error">
              {fieldErrors.affectedVersion}
            </p>
          ) : null}
        </div>
      </div>

      <div>
        <label
          htmlFor="issue-error-signature"
          className="mb-2 block text-sm font-medium"
        >
          Error signature <span className="font-normal text-muted">(optional)</span>
        </label>
        <textarea
          id="issue-error-signature"
          rows={3}
          value={errorSignature}
          onChange={(event) => setErrorSignature(event.target.value)}
          className={inputClassName}
          placeholder="Paste a relevant exception or error signature."
          disabled={submitting}
        />
      </div>

      <div>
        <label
          htmlFor="issue-environment"
          className="mb-2 block text-sm font-medium"
        >
          Environment <span className="font-normal text-muted">(optional)</span>
        </label>
        <textarea
          id="issue-environment"
          rows={3}
          value={environment}
          onChange={(event) => setEnvironment(event.target.value)}
          className={inputClassName}
          placeholder="e.g. Production, Java 21, PostgreSQL 17"
          disabled={submitting}
        />
      </div>

      <button
        type="submit"
        disabled={submitting}
        className="inline-flex items-center justify-center rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Creating..." : "Create issue"}
      </button>
    </form>
  );
}
