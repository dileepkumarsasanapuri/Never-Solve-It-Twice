import "server-only";

import { cookies } from "next/headers";
import { NextResponse } from "next/server";
import { BackendApiError } from "./api-client";

const ACCESS_COOKIE = "nst_access_token";

export async function getAccessToken(): Promise<string | null> {
  const cookieStore = await cookies();
  return cookieStore.get(ACCESS_COOKIE)?.value ?? null;
}

export function apiErrorResponse(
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

export function backendErrorResponse(
  error: unknown,
  fallbackCode: string,
  fallbackMessage: string,
) {
  if (error instanceof BackendApiError) {
    return apiErrorResponse(
      error.status,
      error.code,
      error.message,
      error.fieldErrors,
    );
  }

  return apiErrorResponse(500, fallbackCode, fallbackMessage);
}

export function unauthenticatedResponse() {
  return apiErrorResponse(
    401,
    "UNAUTHENTICATED",
    "Please log in to continue.",
  );
}
