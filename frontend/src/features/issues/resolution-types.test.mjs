import test from "node:test";
import assert from "node:assert/strict";
import { isResolution, isVerification } from "./resolution-types.ts";

const sampleResolutionResponse = {
  id: "11111111-1111-4111-8111-111111111111",
  organizationId: "22222222-2222-4222-8222-222222222222",
  projectId: "33333333-3333-4333-8333-333333333333",
  issueId: "44444444-4444-4444-8444-444444444444",
  authorId: "55555555-5555-4555-8555-555555555555",
  changeSummary: "Fixed premium calculation",
  resolutionSteps: "Updated renewal formula and added regression test.",
  status: "VERIFIED",
  version: 2,
  createdAt: "2026-12-30T09:00:00Z",
  updatedAt: "2026-12-30T09:05:00Z",
};

const sampleVerificationResponse = {
  id: "66666666-6666-4666-8666-666666666666",
  organizationId: "22222222-2222-4222-8222-222222222222",
  projectId: "33333333-3333-4333-8333-333333333333",
  resolutionId: "11111111-1111-4111-8111-111111111111",
  verifierId: "77777777-7777-4777-8777-777777777777",
  method: "AUTOMATED_TEST",
  outcome: "SUCCESS",
  evidenceSummary: "Regression suite passed.",
  evidenceReference: "CI-BUILD-123",
  verifiedAt: "2026-12-30T09:05:00Z",
  createdAt: "2026-12-30T09:05:00Z",
};

test("POST .../verifications payload matches ResolutionResponse, not VerificationResponse", () => {
  assert.equal(isResolution(sampleResolutionResponse), true);
  assert.equal(isVerification(sampleResolutionResponse), false);
});

test("GET .../verifications entries match VerificationResponse", () => {
  assert.equal(isVerification(sampleVerificationResponse), true);
  assert.equal(isResolution(sampleVerificationResponse), false);
});

test("VerificationResponse accepts null evidenceReference", () => {
  assert.equal(
    isVerification({ ...sampleVerificationResponse, evidenceReference: null }),
    true,
  );
});
