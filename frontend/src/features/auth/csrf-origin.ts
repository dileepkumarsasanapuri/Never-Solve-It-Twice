export function parseAllowedOrigins(rawValue: string | undefined): string[] {
  if (!rawValue || !rawValue.trim()) {
    return [];
  }

  const origins = rawValue
    .split(",")
    .map((entry) => entry.trim())
    .filter(Boolean);

  return origins.map((entry) => {
    let url: URL;

    try {
      url = new URL(entry);
    } catch {
      throw new Error(`Invalid origin in ALLOWED_ORIGINS: ${entry}`);
    }

    if (!["http:", "https:"].includes(url.protocol)) {
      throw new Error(`ALLOWED_ORIGINS entry must use HTTP or HTTPS: ${entry}`);
    }

    if (url.origin !== entry.replace(/\/+$/, "")) {
      throw new Error(
        `ALLOWED_ORIGINS entries must be bare origins without paths: ${entry}`,
      );
    }

    return url.origin;
  });
}

export function isAllowedOrigin(
  originHeader: string | null,
  requestUrl: string,
  allowedOrigins: readonly string[],
): boolean {
  if (!originHeader) {
    return false;
  }

  if (allowedOrigins.length > 0) {
    return allowedOrigins.includes(originHeader);
  }

  try {
    return originHeader === new URL(requestUrl).origin;
  } catch {
    return false;
  }
}
