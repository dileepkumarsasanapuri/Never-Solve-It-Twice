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
    typeof candidate.message === "string"
  );
}

export function AddOrganizationMemberForm({
  organizationId,
}: {
  organizationId: string;
}) {
  const router = useRouter();

  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [fieldError, setFieldError] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [success, setSuccess] = useState("");

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldError("");
    setSuccess("");

    const normalizedEmail = email.trim();

    if (
      normalizedEmail.length > 320 ||
      !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)
    ) {
      setFieldError("Enter a valid email address.");
      return;
    }

    setIsSubmitting(true);

    try {
      const csrfToken = await getCsrfToken();

      const response = await authFetch(
        `/api/organizations/${organizationId}/members`,
        {
          method: "POST",
          credentials: "same-origin",
          cache: "no-store",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
            "X-CSRF-Token": csrfToken,
          },
          body: JSON.stringify({ email: normalizedEmail }),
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
          setFieldError(responseBody.fieldErrors?.email ?? "");
        } else {
          setError("Unable to add this member. Please try again.");
        }

        return;
      }

      setEmail("");
      setSuccess("Member added successfully.");
      router.refresh();
    } catch {
      setError(
        "Unable to complete the request. Check your connection and try again.",
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="max-w-xl space-y-4">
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
          htmlFor="member-email"
          className="mb-2 block text-sm font-medium"
        >
          Existing user&apos;s email address
        </label>
        <input
          id="member-email"
          name="email"
          type="email"
          autoComplete="email"
          required
          maxLength={320}
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          aria-invalid={Boolean(fieldError)}
          aria-describedby={fieldError ? "member-email-error" : undefined}
          disabled={isSubmitting}
          placeholder="teammate@company.com"
          className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus disabled:cursor-not-allowed disabled:opacity-60"
        />
        {fieldError ? (
          <p id="member-email-error" className="mt-2 text-sm text-error">
            {fieldError}
          </p>
        ) : null}
      </div>

      <button
        type="submit"
        disabled={isSubmitting}
        className="inline-flex items-center justify-center rounded-lg bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Adding member..." : "Add existing member"}
      </button>
    </form>
  );
}
