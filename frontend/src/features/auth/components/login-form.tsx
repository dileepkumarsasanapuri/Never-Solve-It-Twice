"use client";

import { useState, type FormEvent } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AuthError, login } from "../auth-client";

export function LoginForm() {
  const router = useRouter();

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    setError("");
    setFieldErrors({});
    setIsSubmitting(true);

    try {
      await login({ email, password });
      router.replace("/dashboard");
      router.refresh();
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

  return (
    <section aria-labelledby="login-heading">
      <h1
        id="login-heading"
        className="text-3xl font-semibold tracking-tight sm:text-4xl"
      >
        Welcome back.
      </h1>

      <p className="mt-3 text-sm leading-6 text-secondary">
        Sign in to continue your team&apos;s engineering knowledge journey.
      </p>

      <form onSubmit={handleSubmit} className="mt-9 space-y-6">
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
            htmlFor="email"
            className="mb-2 block text-sm font-medium"
          >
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
          <div className="mb-2 flex items-center justify-between">
            <label htmlFor="password" className="text-sm font-medium">
              Password
            </label>
          </div>
          <input
            id="password"
            name="password"
            type="password"
            autoComplete="current-password"
            required
            maxLength={128}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            aria-invalid={Boolean(fieldErrors.password)}
            aria-describedby={
              fieldErrors.password ? "password-error" : undefined
            }
            className="w-full rounded-lg border border-border bg-surface px-4 py-3 text-sm outline-none transition focus-visible:ring-2 focus-visible:ring-focus"
            placeholder="Enter your password"
            disabled={isSubmitting}
          />
          {fieldErrors.password ? (
            <p id="password-error" className="mt-2 text-sm text-error">
              {fieldErrors.password}
            </p>
          ) : null}
        </div>

        <button
          type="submit"
          disabled={isSubmitting}
          className="flex w-full items-center justify-center rounded-lg bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground transition hover:opacity-90 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
        >
          {isSubmitting ? "Signing in..." : "Sign in"}
        </button>
      </form>

      <p className="mt-7 text-center text-sm text-secondary">
        New to Never Solve It Twice?{" "}
        <Link
          href="/register"
          className="font-semibold text-primary underline-offset-4 hover:underline"
        >
          Create an account
        </Link>
      </p>
    </section>
  );
}
