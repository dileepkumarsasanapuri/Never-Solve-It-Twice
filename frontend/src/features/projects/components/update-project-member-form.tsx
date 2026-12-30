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

export function UpdateProjectMemberForm({
  organizationId,
  projectId,
  userId,
  initialRole,
  initialCanReview,
  canManageReviewerPermission,
}: {
  organizationId: string;
  projectId: string;
  userId: string;
  initialRole: ProjectRole;
  initialCanReview: boolean;
  canManageReviewerPermission: boolean;
}) {
  const router = useRouter();

  const [role, setRole] = useState<ProjectRole>(initialRole);
  const [canReview, setCanReview] = useState(initialCanReview);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);

  const viewerSelected = role === "PROJECT_VIEWER";
  const reviewerPermission = canManageReviewerPermission
    ? canReview && !viewerSelected
    : initialCanReview;

  const viewerUnavailable =
    !canManageReviewerPermission && initialCanReview;

  const hasChanges =
    role !== initialRole || reviewerPermission !== initialCanReview;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setSuccess("");

    if (viewerSelected && reviewerPermission) {
      setError("Viewers cannot have reviewer permission.");
      return;
    }

    if (!hasChanges) {
      setError("There are no changes to save.");
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects/${projectId}/members/${userId}`,
        {
          method: "PATCH",
          credentials: "same-origin",
          cache: "no-store",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
          },
          body: JSON.stringify({
            role,
            canReview: reviewerPermission,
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
        } else {
          setError("Unable to update this member. Please try again.");
        }

        return;
      }

      setSuccess("Project member updated successfully.");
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
    "w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60";

  return (
    <form
      onSubmit={handleSubmit}
      className="mt-3 flex flex-col gap-3 sm:min-w-64"
    >
      {error ? (
        <p role="alert" className="text-xs text-error">
          {error}
        </p>
      ) : null}

      {success ? (
        <p role="status" className="text-xs text-primary">
          {success}
        </p>
      ) : null}

      <div>
        <label
          htmlFor={`project-member-role-${userId}`}
          className="mb-1 block text-xs font-medium text-secondary"
        >
          Change role
        </label>
        <select
          id={`project-member-role-${userId}`}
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
          <option value="PROJECT_VIEWER" disabled={viewerUnavailable}>
            Viewer
          </option>
        </select>
      </div>

      {canManageReviewerPermission ? (
        <label className="flex items-start gap-2 text-xs text-secondary">
          <input
            type="checkbox"
            checked={canReview && !viewerSelected}
            onChange={(event) => setCanReview(event.target.checked)}
            disabled={isSubmitting || viewerSelected}
            className="mt-0.5 size-4 accent-primary"
          />
          <span>Reviewer permission</span>
        </label>
      ) : (
        <p className="text-xs leading-5 text-muted">
          Reviewer permission cannot be changed by project maintainers.
        </p>
      )}

      <button
        type="submit"
        disabled={isSubmitting || !hasChanges}
        className="inline-flex items-center justify-center rounded-lg border border-border px-3 py-2 text-xs font-semibold transition hover:bg-background focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-50"
      >
        {isSubmitting ? "Saving..." : "Save changes"}
      </button>
    </form>
  );
}
