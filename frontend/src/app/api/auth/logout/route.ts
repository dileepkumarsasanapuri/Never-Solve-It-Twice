import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import {
  BackendApiError,
  backendRequest,
} from "@/lib/server/api-client";
import {
  clearAuthCookies,
  getAuthCookies,
} from "@/lib/server/auth-cookies";

function errorResponse(status: number, code: string, message: string) {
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

    return new Response(null, {
      status: 204,
      headers: { "Cache-Control": "no-store" },
    });
  }

  let backendFailure: {
    status: number;
    code: string;
    message: string;
  } | null = null;

  try {
    await backendRequest<void>(
      "/api/v1/auth/logout",
      {
        method: "POST",
        body: { refreshToken },
      },
    );
  } catch (error) {
    if (error instanceof BackendApiError) {
      backendFailure = {
        status: error.status,
        code: error.code,
        message: error.message,
      };
    } else {
      backendFailure = {
        status: 503,
        code: "BACKEND_UNAVAILABLE",
        message: "The backend could not confirm session revocation.",
      };
    }
  } finally {
    await clearAuthCookies();
  }

  if (backendFailure) {
    return errorResponse(
      backendFailure.status,
      backendFailure.code,
      "Your browser session was cleared, but server-side revocation could not be confirmed.",
    );
  }

  return new Response(null, {
    status: 204,
    headers: { "Cache-Control": "no-store" },
  });
}
