import "server-only";

function getRequiredEnv(name: string): string {
  const value = process.env[name]?.trim();

  if (!value) {
    throw new Error(`Missing required environment variable: ${name}`);
  }

  return value;
}

function validateBackendUrl(value: string): string {
  let url: URL;

  try {
    url = new URL(value);
  } catch {
    throw new Error("BACKEND_API_URL must be a valid URL.");
  }

  if (!["http:", "https:"].includes(url.protocol)) {
    throw new Error("BACKEND_API_URL must use HTTP or HTTPS.");
  }

  if (url.username || url.password) {
    throw new Error("BACKEND_API_URL must not contain credentials.");
  }

  return url.toString().replace(/\/+$/, "");
}

export const serverEnv = {
  backendApiUrl: validateBackendUrl(
    getRequiredEnv("BACKEND_API_URL"),
  ),
};
