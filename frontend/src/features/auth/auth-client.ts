
"use client";

import { refreshSession } from "./refresh-client";
import { getCsrfToken } from "./csrf-client";

export interface AuthenticatedUser {
  userId: string;
  authenticated: true;
}

export interface RegistrationResult {
  id: string;
  email: string;
  displayName: string;
  status: string;
}

export interface AuthErrorResponse {
  code: string;
  message: string;
  correlationId?: string;
  fieldErrors?: Record<string, string>;
}

export class AuthError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly fieldErrors?: Record<string, string>,
    public readonly correlationId?: string,
  ) {
    super(message);
    this.name = "AuthError";
  }
}

interface LoginInput {
  email: string;
  password: string;
}

interface RegisterInput {
  email: string;
  password: string;
  displayName: string;
}

interface AuthenticatedResponse {
  authenticated: true;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isStringRecord(value: unknown): value is Record<string, string> {
  return (
    isRecord(value) &&
    Object.values(value).every((item) => typeof item === "string")
  );
}

function isAuthErrorResponse(value: unknown): value is AuthErrorResponse {
  if (!isRecord(value)) {
    return false;
  }

  return (
    typeof value.code === "string" &&
    typeof value.message === "string" &&
    (value.correlationId === undefined ||
      typeof value.correlationId === "string") &&
    (value.fieldErrors === undefined || isStringRecord(value.fieldErrors))
  );
}

function isAuthenticatedResponse(
  value: unknown,
): value is AuthenticatedResponse {
  return isRecord(value) && value.authenticated === true;
}

function isAuthenticatedUser(value: unknown): value is AuthenticatedUser {
  return (
    isRecord(value) &&
    typeof value.userId === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
      value.userId,
    ) &&
    value.authenticated === true
  );
}

function isRegistrationResult(
  value: unknown,
): value is RegistrationResult {
  return (
    isRecord(value) &&
    typeof value.id === "string" &&
    typeof value.email === "string" &&
    typeof value.displayName === "string" &&
    typeof value.status === "string"
  );
}

async function request<T>(
  path: string,
  options: {
    method: "GET" | "POST";
    body?: unknown;
    expectNoContent?: boolean;
  },
  validate: (value: unknown) => value is T,
): Promise<T> {
  let response: Response;

  try {
    const csrfToken =
      options.method === "POST" ? await getCsrfToken() : null;
    response = await fetch(path, {
      method: options.method,
      credentials: "same-origin",
      cache: "no-store",
      headers: {
        Accept: "application/json",
        ...(csrfToken ? { "X-CSRF-Token": csrfToken } : {}),
        ...(options.body !== undefined
          ? { "Content-Type": "application/json" }
          : {}),
      },
      ...(options.body !== undefined
        ? { body: JSON.stringify(options.body) }
        : {}),
    });
  } catch {
    throw new AuthError(
      503,
      "NETWORK_ERROR",
      "Unable to connect. Check your connection and try again.",
    );
  }

  if (!response.ok) {
    let errorBody: unknown;

    try {
      errorBody = await response.json();
    } catch {
      errorBody = null;
    }

    if (isAuthErrorResponse(errorBody)) {
      throw new AuthError(
        response.status,
        errorBody.code,
        errorBody.message,
        errorBody.fieldErrors,
        errorBody.correlationId,
      );
    }

    throw new AuthError(
      response.status,
      "AUTH_REQUEST_FAILED",
      "The authentication request could not be completed.",
    );
  }

  if (options.expectNoContent) {
    if (response.status !== 204) {
      throw new AuthError(
        502,
        "INVALID_RESPONSE",
        "The authentication service returned an unexpected response.",
      );
    }

    return undefined as T;
  }

  if (response.status === 204) {
    throw new AuthError(
      502,
      "INVALID_RESPONSE",
      "The authentication service returned an unexpected empty response.",
    );
  }

  let responseBody: unknown;

  try {
    responseBody = await response.json();
  } catch {
    throw new AuthError(
      502,
      "INVALID_RESPONSE",
      "The authentication service returned an invalid response.",
    );
  }

  if (!validate(responseBody)) {
    throw new AuthError(
      502,
      "INVALID_RESPONSE",
      "The authentication service returned an unexpected response.",
    );
  }

  return responseBody;
}

export async function login(input: LoginInput): Promise<void> {
  await request<AuthenticatedResponse>(
    "/api/auth/login",
    {
      method: "POST",
      body: {
        email: input.email.trim(),
        password: input.password,
      },
    },
    isAuthenticatedResponse,
  );
}

export async function register(
  input: RegisterInput,
): Promise<RegistrationResult> {
  return request<RegistrationResult>(
    "/api/auth/register",
    {
      method: "POST",
      body: {
        email: input.email.trim(),
        password: input.password,
        displayName: input.displayName.trim(),
      },
    },
    isRegistrationResult,
  );
}

export async function getSession(): Promise<AuthenticatedUser> {
  try {
    return await request<AuthenticatedUser>(
      "/api/auth/session",
      { method: "GET" },
      isAuthenticatedUser,
    );
  } catch (error) {
    if (!(error instanceof AuthError) || error.status !== 401) {
      throw error;
    }

    const refreshed = await refreshSession();

    if (!refreshed) {
      throw error;
    }

    return request<AuthenticatedUser>(
      "/api/auth/session",
      { method: "GET" },
      isAuthenticatedUser,
    );
  }
}

export async function logout(): Promise<void> {
  await request<void>(
    "/api/auth/logout",
    {
      method: "POST",
      expectNoContent: true,
    },
    (value): value is void => value === undefined,
  );
}
