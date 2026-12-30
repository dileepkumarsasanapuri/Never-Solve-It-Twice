import test from "node:test";
import assert from "node:assert/strict";
import { isAllowedOrigin, parseAllowedOrigins } from "./csrf-origin.ts";

test("allows exact request origin when ALLOWED_ORIGINS is empty", () => {
  assert.equal(
    isAllowedOrigin("http://localhost:3000", "http://localhost:3000/api/auth/login", []),
    true,
  );
  assert.equal(
    isAllowedOrigin("https://evil.example", "http://localhost:3000/api/auth/login", []),
    false,
  );
});

test("uses explicit ALLOWED_ORIGINS behind reverse proxy", () => {
  const allowed = parseAllowedOrigins("https://app.example.com, https://admin.example.com");

  assert.deepEqual(allowed, ["https://app.example.com", "https://admin.example.com"]);
  assert.equal(
    isAllowedOrigin("https://app.example.com", "http://0.0.0.0:3000/api/auth/login", allowed),
    true,
  );
  assert.equal(
    isAllowedOrigin("http://app.example.com", "http://0.0.0.0:3000/api/auth/login", allowed),
    false,
  );
  assert.equal(
    isAllowedOrigin("https://sub.app.example.com", "http://0.0.0.0:3000/api/auth/login", allowed),
    false,
  );
  assert.equal(
    isAllowedOrigin(null, "http://0.0.0.0:3000/api/auth/login", allowed),
    false,
  );
});

test("rejects ALLOWED_ORIGINS entries with paths or unsupported schemes", () => {
  assert.throws(() => parseAllowedOrigins("https://app.example.com/api"));
  assert.throws(() => parseAllowedOrigins("ftp://app.example.com"));
  assert.throws(() => parseAllowedOrigins("not-a-url"));
});
