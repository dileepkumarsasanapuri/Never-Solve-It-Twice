import "server-only";

import { cookies } from "next/headers";

const ACCESS_COOKIE = "nst_access_token";
const REFRESH_COOKIE = "nst_refresh_token";

const cookieOptions = {
  httpOnly: true,
  secure: process.env.NODE_ENV === "production",
  sameSite: "lax" as const,
  path: "/",
};

export interface AuthTokens {
  accessToken: string;
  refreshToken: string;
  expiresAt: string;
  refreshExpiresAt: string;
}

export interface StoredAuthTokens {
  accessToken?: string;
  refreshToken?: string;
}

function getMaxAge(expiresAt: string): number {
  const expiration = Date.parse(expiresAt);

  if (!Number.isFinite(expiration)) {
    throw new Error("Backend returned an invalid token expiration.");
  }

  const maxAge = Math.floor((expiration - Date.now()) / 1000);

  if (maxAge <= 0) {
    throw new Error("Backend returned an expired token.");
  }

  return maxAge;
}

export async function setAuthCookies(
  tokens: AuthTokens,
): Promise<void> {
  if (
    !tokens.accessToken ||
    !tokens.refreshToken ||
    !tokens.expiresAt ||
    !tokens.refreshExpiresAt
  ) {
    throw new Error("Backend returned incomplete authentication tokens.");
  }

  const accessMaxAge = getMaxAge(tokens.expiresAt);
  const refreshMaxAge = getMaxAge(tokens.refreshExpiresAt);

  const cookieStore = await cookies();

  cookieStore.set(ACCESS_COOKIE, tokens.accessToken, {
    ...cookieOptions,
    maxAge: accessMaxAge,
  });

  cookieStore.set(REFRESH_COOKIE, tokens.refreshToken, {
    ...cookieOptions,
    maxAge: refreshMaxAge,
  });
}

export async function getAuthCookies(): Promise<StoredAuthTokens> {
  const cookieStore = await cookies();

  return {
    accessToken: cookieStore.get(ACCESS_COOKIE)?.value,
    refreshToken: cookieStore.get(REFRESH_COOKIE)?.value,
  };
}

export async function clearAuthCookies(): Promise<void> {
  const cookieStore = await cookies();

  cookieStore.set(ACCESS_COOKIE, "", {
    ...cookieOptions,
    maxAge: 0,
  });

  cookieStore.set(REFRESH_COOKIE, "", {
    ...cookieOptions,
    maxAge: 0,
  });
}
