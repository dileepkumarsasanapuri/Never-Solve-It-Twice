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

export function CreateProjectForm({
  organizationId,
}: {
  organizationId: string;
}) {
  const router = useRouter();

  const [name, setName] = useState("");
  const [slug, setSlug] = useState("");
  const [description, setDescription] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});

    const normalizedName = name.trim();
    const normalizedSlug = slug.trim();
    const normalizedDescription = description.trim();

    const validationErrors: Record<string, string> = {};

    if (!normalizedName || normalizedName.length > 150) {
      validationErrors.name =
        "Enter a project name between 1 and 150 characters.";
    }

    if (
      !/^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(normalizedSlug) ||
      normalizedSlug.length > 100
    ) {
      validationErrors.slug =
        "Use lowercase letters, numbers, and single hyphens.";
    }

    if (normalizedDescription.length > 2000) {
      validationErrors.description =
        "Description must be 2000 characters or fewer.";
    }

    if (Object.keys(validationErrors).length > 0) {
      setFieldErrors(validationErrors);
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/projects`,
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
            name: normalizedName,
            slug: normalizedSlug,
            description: normalizedDescription || null,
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
          setError("Unable to create the project. Please try again.");
        }

        return;
      }

      setName("");
      setSlug("");
      setDescription("");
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
        <label
          htmlFor="project-name"
          className="mb-2 block text-sm font-medium"
        >
          Project name
        </label>
        <input
          id="project-name"
          name="name"
          type="text"
          required
          maxLength={150}
          value={name}
          onChange={(event) => setName(event.target.value)}
          aria-invalid={Boolean(fieldErrors.name)}
          aria-describedby={
            fieldErrors.name ? "project-name-error" : undefined
          }
          className={inputClassName}
          placeholder="e.g. Payments Platform"
          disabled={isSubmitting}
        />
        {fieldErrors.name ? (
          <p id="project-name-error" className="mt-2 text-sm text-error">
            {fieldErrors.name}
          </p>
        ) : null}
      </div>

      <div>
        <label
          htmlFor="project-slug"
          className="mb-2 block text-sm font-medium"
        >
          Project URL slug
        </label>
        <input
          id="project-slug"
          name="slug"
          type="text"
          required
          maxLength={100}
          autoCapitalize="none"
          spellCheck={false}
          value={slug}
          onChange={(event) => setSlug(event.target.value)}
          aria-invalid={Boolean(fieldErrors.slug)}
          aria-describedby={
            fieldErrors.slug
              ? "project-slug-error"
              : "project-slug-hint"
          }
          className={inputClassName}
          placeholder="payments-platform"
          disabled={isSubmitting}
        />
        <p
          id="project-slug-hint"
          className="mt-2 text-xs leading-5 text-muted"
        >
          Unique within this organization. Use lowercase letters and numbers
          separated by single hyphens.
        </p>
        {fieldErrors.slug ? (
          <p id="project-slug-error" className="mt-2 text-sm text-error">
            {fieldErrors.slug}
          </p>
        ) : null}
      </div>

      <div>
        <label
          htmlFor="project-description"
          className="mb-2 block text-sm font-medium"
        >
          Description <span className="font-normal text-muted">(optional)</span>
        </label>
        <textarea
          id="project-description"
          name="description"
          rows={4}
          maxLength={2000}
          value={description}
          onChange={(event) => setDescription(event.target.value)}
          aria-invalid={Boolean(fieldErrors.description)}
          aria-describedby={
            fieldErrors.description
              ? "project-description-error"
              : "project-description-hint"
          }
          className={inputClassName}
          placeholder="What does this project own or support?"
          disabled={isSubmitting}
        />
        <p
          id="project-description-hint"
          className="mt-2 text-xs leading-5 text-muted"
        >
          Up to 2000 characters.
        </p>
        {fieldErrors.description ? (
          <p
            id="project-description-error"
            className="mt-2 text-sm text-error"
          >
            {fieldErrors.description}
          </p>
        ) : null}
      </div>

      <button
        type="submit"
        disabled={isSubmitting}
        className="inline-flex items-center justify-center rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Creating..." : "Create project"}
      </button>
    </form>
  );
}
