import "server-only";

import { randomUUID } from "node:crypto";
import { serverEnv } from "./env";

export interface ApiErrorResponse {
  code: string;
  message: string;
  correlationId?: string;
  fieldErrors?: Record<string, string>;
  details?: Record<string, unknown>;
}

export class BackendApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly correlationId?: string,
    public readonly fieldErrors?: Record<string, string>,
    public readonly details?: Record<string, unknown>,
  ) {
    super(message);
    this.name = "BackendApiError";
  }
}

interface BackendRequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  accessToken?: string;
  headers?: HeadersInit;
}

function isApiErrorResponse(
  value: unknown,
): value is ApiErrorResponse {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.code === "string" &&
    typeof candidate.message === "string"
  );
}

export async function backendRequest<T>(
  path: string,
  options: BackendRequestOptions = {},
): Promise<T> {
  if (!path.startsWith("/") || path.startsWith("//")) {
    throw new Error("Backend API path must be an absolute path.");
  }

  const correlationId = randomUUID();

  const headers = new Headers(options.headers);

  headers.set("Accept", "application/json");
  headers.set("X-Correlation-ID", correlationId);

  if (options.body !== undefined) {
    headers.set("Content-Type", "application/json");
  }

  if (options.accessToken) {
    headers.set("Authorization", `Bearer ${options.accessToken}`);
  }

  let response: Response;

  try {
    response = await fetch(
      `${serverEnv.backendApiUrl}${path}`,
      {
        method: options.method ?? "GET",
        headers,
        body:
          options.body !== undefined
            ? JSON.stringify(options.body)
            : undefined,
        cache: "no-store",
      },
    );
  } catch {
    throw new BackendApiError(
      503,
      "BACKEND_UNAVAILABLE",
      "The backend service is currently unavailable.",
      correlationId,
    );
  }

  if (!response.ok) {
    let errorBody: unknown;

    try {
      errorBody = await response.json();
    } catch {
      errorBody = null;
    }

    if (isApiErrorResponse(errorBody)) {
      throw new BackendApiError(
        response.status,
        errorBody.code,
        errorBody.message,
        errorBody.correlationId ?? correlationId,
        errorBody.fieldErrors,
        errorBody.details,
      );
    }

    throw new BackendApiError(
      response.status,
      "BACKEND_ERROR",
      "The request could not be completed.",
      correlationId,
    );
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return (await response.json()) as T;
}
