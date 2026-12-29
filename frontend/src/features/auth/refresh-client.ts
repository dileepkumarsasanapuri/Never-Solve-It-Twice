"use client";

import { getCsrfToken } from "./csrf-client";

let refreshPromise: Promise<boolean> | null = null;

export function refreshSession(): Promise<boolean> {
  if (refreshPromise) {
    return refreshPromise;
  }

  if (typeof navigator === "undefined" || !navigator.locks) {
    return Promise.resolve(false);
  }

  const operation: Promise<boolean> = (async () => {
    try {
      return await navigator.locks.request(
        "nst-auth-refresh",
        async (): Promise<boolean> => {
          try {
            const csrfToken = await getCsrfToken();
            const response = await fetch("/api/auth/refresh", {
              method: "POST",
              credentials: "same-origin",
              cache: "no-store",
              headers: { "X-CSRF-Token": csrfToken },
            });

            return response.ok;
          } catch {
            return false;
          }
        },
      );
    } catch {
      return false;
    }
  })();

  const tracked: Promise<boolean> = operation.finally(() => {
    if (refreshPromise === tracked) {
      refreshPromise = null;
    }
  });

  refreshPromise = tracked;

  return tracked;
}
