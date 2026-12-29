import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import {
  BackendApiError,
  backendRequest,
} from "@/lib/server/api-client";
import {
  clearAuthCookies,
  getAuthCookies,
  setAuthCookies,
} from "@/lib/server/auth-cookies";

interface RefreshResponse {
  accessToken: string;
  tokenType: string;
  expiresAt: string;
  refreshToken: string;
  refreshExpiresAt: string;
}

function errorResponse(
  status: number,
  code: string,
  message: string,
) {
  return NextResponse.json(
    { code, message },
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

  const { refreshToken } = await getAuthCookies();

  if (!refreshToken) {
    await clearAuthCookies();

    return errorResponse(
      401,
      "UNAUTHENTICATED",
      "Your session has expired. Please log in again.",
    );
  }

  try {
    const tokens = await backendRequest<RefreshResponse>(
      "/api/v1/auth/refresh",
      {
        method: "POST",
        body: { refreshToken },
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
      if (error.status === 401) {
        await clearAuthCookies();
      }

      return errorResponse(
        error.status,
        error.code,
        error.status === 401
          ? "Your session has expired. Please log in again."
          : error.message,
      );
    }

    return errorResponse(
      500,
      "REFRESH_ERROR",
      "Unable to refresh your session.",
    );
  }
}
