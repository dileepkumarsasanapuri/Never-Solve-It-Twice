"use client";

import { createAuthFetch } from "./auth-fetch-core";
import { refreshSession } from "./refresh-client";

export { createAuthFetch };

export const authFetch: typeof fetch = createAuthFetch(
  (input, init) => fetch(input, init),
  refreshSession,
);
