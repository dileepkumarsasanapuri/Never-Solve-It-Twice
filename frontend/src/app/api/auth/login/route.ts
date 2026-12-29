import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import {
  BackendApiError,
  backendRequest,
} from "@/lib/server/api-client";
import {
  setAuthCookies,
  type AuthTokens,
} from "@/lib/server/auth-cookies";

interface LoginRequest {
  email: string;
  password: string;
}

function isLoginRequest(value: unknown): value is LoginRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.email === "string" &&
    candidate.email.trim().length > 0 &&
    candidate.email.length <= 320 &&
    typeof candidate.password === "string" &&
    candidate.password.length > 0 &&
    candidate.password.length <= 128
  );
}

function errorResponse(
  status: number,
  code: string,
  message: string,
  fieldErrors?: Record<string, string>,
) {
  return NextResponse.json(
    {
      code,
      message,
      ...(fieldErrors ? { fieldErrors } : {}),
    },
    {
      status,
      headers: { "Cache-Control": "no-store" },
    },
  );
}

export async function POST(request: Request) {
  const csrfFailure = await validateCsrfRequest(request);

  if (csrfFailure !== null) {
    return errorResponse(
      403,
      csrfFailure,
      csrfFailure === "INVALID_ORIGIN"
        ? "The request origin is not allowed."
        : "The request security token is missing or invalid.",
    );
  }


  let body: unknown;

  try {
    body = await request.json();
  } catch {
    return errorResponse(
      400,
      "INVALID_REQUEST",
      "A valid JSON request body is required.",
    );
  }

  if (!isLoginRequest(body)) {
    return errorResponse(
      400,
      "VALIDATION_ERROR",
      "Please provide a valid email and password.",
    );
  }

  try {
    const tokens = await backendRequest<AuthTokens>(
      "/api/v1/auth/login",
      {
        method: "POST",
        body: {
          email: body.email.trim(),
          password: body.password,
        },
      },
    );

    await setAuthCookies(tokens);

    return NextResponse.json(
      { authenticated: true },
      {
        status: 200,
        headers: { "Cache-Control": "no-store" },
      },
    );
  } catch (error) {
    if (error instanceof BackendApiError) {
      return errorResponse(
        error.status,
        error.code,
        error.message,
        error.fieldErrors,
      );
    }

    return errorResponse(
      500,
      "AUTHENTICATION_ERROR",
      "Unable to complete authentication.",
    );
  }
}
