"use client";

import { useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { getCsrfToken } from "@/features/auth/csrf-client";
import { authFetch } from "@/features/auth/auth-fetch";

type ProjectRole =
  | "PROJECT_MAINTAINER"
  | "PROJECT_CONTRIBUTOR"
  | "PROJECT_VIEWER";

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

export function AddProjectMemberForm({
  organizationId,
  projectId,
  canGrantReviewerPermission,
}: {
  organizationId: string;
  projectId: string;
  canGrantReviewerPermission: boolean;
}) {
  const router = useRouter();

  const [email, setEmail] = useState("");
  const [role, setRole] = useState<ProjectRole>("PROJECT_CONTRIBUTOR");
  const [canReview, setCanReview] = useState(false);
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [success, setSuccess] = useState("");

  const viewerSelected = role === "PROJECT_VIEWER";
  const reviewerPermissionAvailable =
    canGrantReviewerPermission && !viewerSelected;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});
    setSuccess("");

    const normalizedEmail = email.trim();

    const validationErrors: Record<string, string> = {};

    if (
      !normalizedEmail ||
      normalizedEmail.length > 320 ||
      !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)
    ) {
      validationErrors.email = "Enter a valid email address.";
    }

    if (viewerSelected && canReview) {
      validationErrors.canReview =
        "Viewers cannot have reviewer permission.";
    }

    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors);
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/members`,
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
            email: normalizedEmail,
            role,
            canReview: reviewerPermissionAvailable && canReview,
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
          setError("Unable to add this project member. Please try again.");
        }

        return;
      }

      setEmail("");
      setRole("PROJECT_CONTRIBUTOR");
      setCanReview(false);
      setSuccess("Project member added successfully.");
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

  return (
    <form onSubmit={handleSubmit} className="max-w-xl space-y-5">
      {error ? (
        <div
          role="alert"
          className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
        >
          {error}
        </div>
      ) : null}

      {success ? (
        <p role="status" className="text-sm text-primary">
          {success}
        </p>
      ) : null}

      <div>
        <label
          htmlFor="project-member-email"
          className="mb-2 block text-sm font-medium"
        >
          Existing organization member&apos;s email
        </label>
        <input
          id="project-member-email"
          name="email"
          type="email"
          autoComplete="email"
          required
          maxLength={320}
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          aria-invalid={Boolean(fieldErrors.email)}
          aria-describedby={
            fieldErrors.email ? "project-member-email-error" : undefined
          }
          disabled={isSubmitting}
          placeholder="teammate@company.com"
          className={inputClassName}
        />
        {fieldErrors.email ? (
          <p
            id="project-member-email-error"
            className="mt-2 text-sm text-error"
          >
            {fieldErrors.email}
          </p>
        ) : null}
      </div>

      <div>
        <label
          htmlFor="project-member-role"
          className="mb-2 block text-sm font-medium"
        >
          Project role
        </label>
        <select
          id="project-member-role"
          name="role"
          value={role}
          onChange={(event) => {
            const nextRole = event.target.value as ProjectRole;
            setRole(nextRole);

            if (nextRole === "PROJECT_VIEWER") {
              setCanReview(false);
            }
          }}
          disabled={isSubmitting}
          className={inputClassName}
        >
          <option value="PROJECT_CONTRIBUTOR">Contributor</option>
          <option value="PROJECT_MAINTAINER">Maintainer</option>
          <option value="PROJECT_VIEWER">Viewer</option>
        </select>
        {fieldErrors.role ? (
          <p className="mt-2 text-sm text-error">{fieldErrors.role}</p>
        ) : null}
      </div>

      {canGrantReviewerPermission ? (
        <div>
          <label className="flex items-start gap-3 text-sm">
            <input
              type="checkbox"
              checked={canReview}
              onChange={(event) => setCanReview(event.target.checked)}
              disabled={isSubmitting || viewerSelected}
              className="mt-1 size-4 accent-primary"
            />
            <span>
              <span className="font-medium">Grant reviewer permission</span>
              <span className="mt-1 block text-xs leading-5 text-muted">
                Review and approve learning proposals. Viewers cannot be
                reviewers.
              </span>
            </span>
          </label>
          {fieldErrors.canReview ? (
            <p className="mt-2 text-sm text-error">
              {fieldErrors.canReview}
            </p>
          ) : null}
        </div>
      ) : (
        <p className="text-xs leading-5 text-muted">
          Reviewer permission can only be granted by an organization owner or
          administrator.
        </p>
      )}

      <button
        type="submit"
        disabled={isSubmitting}
        className="inline-flex items-center justify-center rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Adding member..." : "Add project member"}
      </button>
    </form>
  );
}
