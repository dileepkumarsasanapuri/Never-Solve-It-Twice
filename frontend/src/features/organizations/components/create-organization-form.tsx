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

export function CreateOrganizationForm() {
  const router = useRouter();

  const [name, setName] = useState("");
  const [slug, setSlug] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});

    const normalizedName = name.trim();
    const normalizedSlug = slug.trim();

    if (!normalizedName || normalizedName.length > 150) {
      setFieldErrors({
        name: "Enter a name between 1 and 150 characters.",
      });
      return;
    }

    if (
      !/^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(normalizedSlug) ||
      normalizedSlug.length > 100
    ) {
      setFieldErrors({
        slug: "Use lowercase letters, numbers, and single hyphens.",
      });
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch("/api/organizations", {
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
        }),
      });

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
          setError("Unable to create the organization. Please try again.");
        }

        return;
      }

      router.refresh();
      setName("");
      setSlug("");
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
          htmlFor="organization-name"
          className="mb-2 block text-sm font-medium"
        >
          Organization name
        </label>
        <input
          id="organization-name"
          name="name"
          type="text"
          required
          maxLength={150}
          autoComplete="organization"
          value={name}
          onChange={(event) => setName(event.target.value)}
          aria-invalid={Boolean(fieldErrors.name)}
          aria-describedby={
            fieldErrors.name ? "organization-name-error" : undefined
          }
          className={inputClassName}
          placeholder="e.g. Acme Engineering"
          disabled={isSubmitting}
        />
        {fieldErrors.name ? (
          <p id="organization-name-error" className="mt-2 text-sm text-error">
            {fieldErrors.name}
          </p>
        ) : null}
      </div>

      <div>
        <label
          htmlFor="organization-slug"
          className="mb-2 block text-sm font-medium"
        >
          Organization URL slug
        </label>
        <input
          id="organization-slug"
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
              ? "organization-slug-error"
              : "organization-slug-hint"
          }
          className={inputClassName}
          placeholder="acme-engineering"
          disabled={isSubmitting}
        />
        <p
          id="organization-slug-hint"
          className="mt-2 text-xs leading-5 text-muted"
        >
          Lowercase letters and numbers separated by single hyphens.
        </p>
        {fieldErrors.slug ? (
          <p id="organization-slug-error" className="mt-2 text-sm text-error">
            {fieldErrors.slug}
          </p>
        ) : null}
      </div>

      <button
        type="submit"
        disabled={isSubmitting}
        className="inline-flex items-center justify-center rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Creating..." : "Create organization"}
      </button>
    </form>
  );
}
