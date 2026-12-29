import { NextResponse } from "next/server";
import {
  BackendApiError,
  backendRequest,
} from "@/lib/server/api-client";
import { getAuthCookies } from "@/lib/server/auth-cookies";

interface AuthenticatedUserResponse {
  userId: string;
  authenticated: boolean;
}

function errorResponse(status: number, code: string, message: string) {
  return NextResponse.json(
    { code, message },
    {
      status,
      headers: { "Cache-Control": "no-store" },
    },
  );
}

export async function GET() {
  const { accessToken } = await getAuthCookies();

  if (!accessToken) {
    return errorResponse(
      401,
      "UNAUTHENTICATED",
      "Please log in to continue.",
    );
  }

  try {
    const user = await backendRequest<AuthenticatedUserResponse>(
      "/api/v1/auth/me",
      {
        accessToken,
      },
    );

    if (!user.authenticated || !user.userId) {
      return errorResponse(
        401,
        "UNAUTHENTICATED",
        "Please log in to continue.",
      );
    }

    return NextResponse.json(user, {
      status: 200,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    if (error instanceof BackendApiError) {
      return errorResponse(
        error.status,
        error.code,
        error.status === 401
          ? "Your session has expired."
          : error.message,
      );
    }

    return errorResponse(
      500,
      "AUTHENTICATION_ERROR",
      "Unable to verify your session.",
    );
  }
}
