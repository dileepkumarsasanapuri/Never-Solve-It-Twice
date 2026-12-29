import "server-only";

import { io } from "next/cache";
import { redirect } from "next/navigation";
import {
  BackendApiError,
  backendRequest,
} from "./api-client";
import { getAuthCookies } from "./auth-cookies";

export interface AuthenticatedUser {
  userId: string;
  authenticated: true;
}

export async function requireAuthenticatedUser(): Promise<AuthenticatedUser> {
  const { accessToken } = await getAuthCookies();

  if (!accessToken) {
    redirect("/login");
  }

  await io();

  try {
    const user = await backendRequest<{
      userId: string;
      authenticated: boolean;
    }>("/api/v1/auth/me", {
      accessToken,
    });

    if (
      user.authenticated !== true ||
      typeof user.userId !== "string" ||
      !user.userId
    ) {
      redirect("/login");
    }

    return {
      userId: user.userId,
      authenticated: true,
    };
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    throw error;
  }
}
