import "server-only";

import { randomBytes, timingSafeEqual } from "node:crypto";
import { cookies } from "next/headers";
import { isAllowedOrigin } from "@/features/auth/csrf-origin";
import { serverEnv } from "./env";

const CSRF_COOKIE = "nst_csrf_token";
const CSRF_HEADER = "x-csrf-token";
const TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

const cookieOptions = {
  httpOnly: false,
  secure: process.env.NODE_ENV === "production",
  sameSite: "strict" as const,
  path: "/",
};

export async function getOrCreateCsrfToken(): Promise<string> {
  const cookieStore = await cookies();
  const existing = cookieStore.get(CSRF_COOKIE)?.value;

  if (existing && TOKEN_PATTERN.test(existing)) {
    return existing;
  }

  const token = randomBytes(32).toString("base64url");

  cookieStore.set(CSRF_COOKIE, token, {
    ...cookieOptions,
    maxAge: 60 * 60 * 2,
  });

  return token;
}

export async function validateCsrfRequest(
  request: Request,
): Promise<"INVALID_ORIGIN" | "CSRF_VALIDATION_FAILED" | null> {
  const origin = request.headers.get("origin");

  if (!isAllowedOrigin(origin, request.url, serverEnv.allowedOrigins)) {
    return "INVALID_ORIGIN";
  }

  const cookieStore = await cookies();
  const cookieToken = cookieStore.get(CSRF_COOKIE)?.value;
  const headerToken = request.headers.get(CSRF_HEADER);

  if (
    !cookieToken ||
    !headerToken ||
    !TOKEN_PATTERN.test(cookieToken) ||
    !TOKEN_PATTERN.test(headerToken)
  ) {
    return "CSRF_VALIDATION_FAILED";
  }

  const cookieBuffer = Buffer.from(cookieToken);
  const headerBuffer = Buffer.from(headerToken);

  return cookieBuffer.length === headerBuffer.length &&
    timingSafeEqual(cookieBuffer, headerBuffer)
    ? null
    : "CSRF_VALIDATION_FAILED";
}
