"use client";

import { useState, type FormEvent } from "react";
import Link from "next/link";
import { AuthError, register } from "../auth-client";

export function RegisterForm() {
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [registeredEmail, setRegisteredEmail] = useState("");

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});

    if (password !== confirmPassword) {
      setFieldErrors({ confirmPassword: "Passwords do not match." });
      return;
    }

    setIsSubmitting(true);

    try {
      const result = await register({ displayName, email, password });
      setRegisteredEmail(result.email);
    } catch (cause) {
      if (cause instanceof AuthError) {
        setError(cause.message);
        setFieldErrors(cause.fieldErrors ?? {});
      } else {
        setError("Something went wrong. Please try again.");
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  if (registeredEmail) {
    return (
      <section aria-labelledby="registration-success-heading">
        <div
          className="mb-6 flex size-12 items-center justify-center rounded-full bg-primary/10 text-xl text-primary"
          aria-hidden="true"
        >
          ✓
        </div>

        <h1
          id="registration-success-heading"
          className="text-3xl font-semibold tracking-tight sm:text-4xl"
        >
          Account created.
        </h1>

        <p className="mt-4 text-sm leading-6 text-secondary">
          Your account for{" "}
          <span className="font-medium text-foreground">
            {registeredEmail}
          </span>{" "}
          has been created. You can now sign in.
        </p>

        <Link
          href="/login"
          className="mt-8 flex w-full items-center justify-center rounded-lg bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus"
        >
          Continue to sign in
        </Link>
      </section>
    );
  }

  return (
    <section aria-labelledby="register-heading">
      <h1
        id="register-heading"
        className="text-3xl font-semibold tracking-tight sm:text-4xl"
      >
        Create your account.
      </h1>

      <p className="mt-3 text-sm leading-6 text-secondary">
        Start building your team&apos;s engineering knowledge.
      </p>

      <form onSubmit={handleSubmit} className="mt-9 space-y-5">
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
            htmlFor="displayName"
            className="mb-2 block text-sm font-medium"
          >
            Full name
          </label>
          <input
            id="displayName"
            name="displayName"
            type="text"
            autoComplete="name"
            required
            maxLength={120}
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            aria-invalid={Boolean(fieldErrors.displayName)}
            aria-describedby={
              fieldErrors.displayName ? "displayName-error" : undefined
            }
            className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            placeholder="Your name"
            disabled={isSubmitting}
          />
          {fieldErrors.displayName ? (
            <p id="displayName-error" className="mt-2 text-sm text-error">
              {fieldErrors.displayName}
            </p>
          ) : null}
        </div>

        <div>
          <label htmlFor="email" className="mb-2 block text-sm font-medium">
            Email address
          </label>
          <input
            id="email"
            name="email"
            type="email"
            autoComplete="email"
            required
            maxLength={320}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            aria-invalid={Boolean(fieldErrors.email)}
            aria-describedby={fieldErrors.email ? "email-error" : undefined}
            className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            placeholder="you@company.com"
            disabled={isSubmitting}
          />
          {fieldErrors.email ? (
            <p id="email-error" className="mt-2 text-sm text-error">
              {fieldErrors.email}
            </p>
          ) : null}
        </div>

        <div>
          <label htmlFor="password" className="mb-2 block text-sm font-medium">
            Password
          </label>
          <input
            id="password"
            name="password"
            type="password"
            autoComplete="new-password"
            required
            minLength={8}
            maxLength={128}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            aria-invalid={Boolean(fieldErrors.password)}
            aria-describedby={
              fieldErrors.password ? "password-error" : "password-hint"
            }
            className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            placeholder="At least 8 characters"
            disabled={isSubmitting}
          />
          {fieldErrors.password ? (
            <p id="password-error" className="mt-2 text-sm text-error">
              {fieldErrors.password}
            </p>
          ) : (
            <p id="password-hint" className="mt-2 text-xs text-muted">
              Use between 8 and 128 characters.
            </p>
          )}
        </div>

        <div>
          <label
            htmlFor="confirmPassword"
            className="mb-2 block text-sm font-medium"
          >
            Confirm password
          </label>
          <input
            id="confirmPassword"
            name="confirmPassword"
            type="password"
            autoComplete="new-password"
            required
            minLength={8}
            maxLength={128}
            value={confirmPassword}
            onChange={(event) => setConfirmPassword(event.target.value)}
            aria-invalid={Boolean(fieldErrors.confirmPassword)}
            aria-describedby={
              fieldErrors.confirmPassword ? "confirmPassword-error" : undefined
            }
            className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            placeholder="Enter your password again"
            disabled={isSubmitting}
          />
          {fieldErrors.confirmPassword ? (
            <p id="confirmPassword-error" className="mt-2 text-sm text-error">
              {fieldErrors.confirmPassword}
            </p>
          ) : null}
        </div>

        <button
          type="submit"
          disabled={isSubmitting}
          className="flex w-full items-center justify-center rounded-lg bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
        >
          {isSubmitting ? "Creating account..." : "Create account"}
        </button>
      </form>

      <p className="mt-7 text-center text-sm text-secondary">
        Already have an account?{" "}
        <Link
          href="/login"
          className="font-semibold text-primary underline-offset-4 hover:underline"
        >
          Sign in
        </Link>
      </p>
    </section>
  );
}
