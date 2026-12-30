export type ResolutionStatus =
  | "RECORDED"
  | "PENDING_VERIFICATION"
  | "VERIFIED"
  | "VERIFICATION_FAILED"
  | "WITHDRAWN";

export type VerificationOutcome = "SUCCESS" | "FAILURE";

export interface Resolution {
  id: string;
  organizationId: string;
  projectId: string;
  issueId: string;
  authorId: string;
  changeSummary: string;
  resolutionSteps: string;
  status: ResolutionStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface Verification {
  id: string;
  organizationId: string;
  projectId: string;
  resolutionId: string;
  verifierId: string;
  method: string;
  outcome: VerificationOutcome;
  evidenceSummary: string;
  evidenceReference: string | null;
  verifiedAt: string;
  createdAt: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function isResolution(value: unknown): value is Resolution {
  if (!isRecord(value)) return false;

  return (
    typeof value.id === "string" &&
    typeof value.organizationId === "string" &&
    typeof value.projectId === "string" &&
    typeof value.issueId === "string" &&
    typeof value.authorId === "string" &&
    typeof value.changeSummary === "string" &&
    typeof value.resolutionSteps === "string" &&
    typeof value.status === "string" &&
    [
      "RECORDED",
      "PENDING_VERIFICATION",
      "VERIFIED",
      "VERIFICATION_FAILED",
      "WITHDRAWN",
    ].includes(value.status) &&
    typeof value.version === "number" &&
    typeof value.createdAt === "string" &&
    typeof value.updatedAt === "string"
  );
}

export function isVerification(value: unknown): value is Verification {
  if (!isRecord(value)) return false;

  return (
    typeof value.id === "string" &&
    typeof value.organizationId === "string" &&
    typeof value.projectId === "string" &&
    typeof value.resolutionId === "string" &&
    typeof value.verifierId === "string" &&
    typeof value.method === "string" &&
    (value.outcome === "SUCCESS" || value.outcome === "FAILURE") &&
    typeof value.evidenceSummary === "string" &&
    (typeof value.evidenceReference === "string" ||
      value.evidenceReference === null) &&
    typeof value.verifiedAt === "string" &&
    typeof value.createdAt === "string"
  );
}
