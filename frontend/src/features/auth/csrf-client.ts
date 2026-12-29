"use client";

interface CsrfResponse {
  csrfToken: string;
}

function isCsrfResponse(value: unknown): value is CsrfResponse {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.csrfToken === "string" &&
    /^[A-Za-z0-9_-]{43}$/.test(candidate.csrfToken)
  );
}

async function fetchCsrfToken(): Promise<string> {
  const response = await fetch("/api/auth/csrf", {
    method: "GET",
    credentials: "same-origin",
    cache: "no-store",
    headers: {
      Accept: "application/json",
    },
  });

  if (!response.ok) {
    throw new Error("Unable to initialize request security.");
  }

  const body: unknown = await response.json();

  if (!isCsrfResponse(body)) {
    throw new Error("The security endpoint returned an invalid response.");
  }

  return body.csrfToken;
}

export async function getCsrfToken(): Promise<string> {
  if (typeof navigator !== "undefined" && navigator.locks) {
    return navigator.locks.request(
      "nst-csrf-init",
      fetchCsrfToken,
    );
  }

  return fetchCsrfToken();
}
