import test from "node:test";
import assert from "node:assert/strict";
import { createAuthFetch } from "./auth-fetch-core.ts";

test("retries once after successful refresh on 401", async () => {
  const calls = [];
  let refreshCalls = 0;

  const authFetch = createAuthFetch(
    async (input, init) => {
      calls.push({ input, init });
      return new Response(null, { status: calls.length === 1 ? 401 : 200 });
    },
    async () => {
      refreshCalls += 1;
      return true;
    },
  );

  const response = await authFetch("/api/test", { method: "POST" });

  assert.equal(response.status, 200);
  assert.equal(calls.length, 2);
  assert.equal(refreshCalls, 1);
  assert.equal(calls[0].init.credentials, "same-origin");
  assert.equal(calls[0].init.cache, "no-store");
});

test("does not retry when refresh fails", async () => {
  let fetchCalls = 0;

  const authFetch = createAuthFetch(
    async () => {
      fetchCalls += 1;
      return new Response(null, { status: 401 });
    },
    async () => false,
  );

  const response = await authFetch("/api/test");

  assert.equal(response.status, 401);
  assert.equal(fetchCalls, 1);
});

test("does not refresh on non-401 responses", async () => {
  let refreshCalls = 0;

  const authFetch = createAuthFetch(
    async () => new Response(null, { status: 403 }),
    async () => {
      refreshCalls += 1;
      return true;
    },
  );

  const response = await authFetch("/api/test");

  assert.equal(response.status, 403);
  assert.equal(refreshCalls, 0);
});

test("stops after a single retry even if retry returns 401", async () => {
  let fetchCalls = 0;
  let refreshCalls = 0;

  const authFetch = createAuthFetch(
    async () => {
      fetchCalls += 1;
      return new Response(null, { status: 401 });
    },
    async () => {
      refreshCalls += 1;
      return true;
    },
  );

  const response = await authFetch("/api/test");

  assert.equal(response.status, 401);
  assert.equal(fetchCalls, 2);
  assert.equal(refreshCalls, 1);
});
