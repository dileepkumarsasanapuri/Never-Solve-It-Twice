import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import {
  BackendApiError,
  backendRequest,
} from "@/lib/server/api-client";

interface RegisterRequest {
  email: string;
  password: string;
  displayName: string;
}

interface RegistrationResponse {
  id: string;
  email: string;
  displayName: string;
  status: string;
}

function isRegisterRequest(value: unknown): value is RegisterRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.email === "string" &&
    candidate.email.trim().length > 0 &&
    candidate.email.length <= 320 &&
    /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(candidate.email.trim()) &&
    typeof candidate.password === "string" &&
    candidate.password.length >= 8 &&
    candidate.password.length <= 128 &&
    typeof candidate.displayName === "string" &&
    candidate.displayName.trim().length > 0 &&
    candidate.displayName.length <= 120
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

  if (!isRegisterRequest(body)) {
    return errorResponse(
      400,
      "VALIDATION_ERROR",
      "Please provide a valid email, password, and display name.",
    );
  }

  try {
    const registration = await backendRequest<RegistrationResponse>(
      "/api/v1/auth/register",
      {
        method: "POST",
        body: {
          email: body.email.trim(),
          password: body.password,
          displayName: body.displayName.trim(),
        },
      },
    );

    return NextResponse.json(registration, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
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
      "REGISTRATION_ERROR",
      "Unable to complete registration.",
    );
  }
}
