import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import { backendRequest } from "@/lib/server/api-client";
import {
  apiErrorResponse,
  backendErrorResponse,
  getAccessToken,
  unauthenticatedResponse,
} from "@/lib/server/api-route-utils";

interface RouteContext {
  params: Promise<{
    organizationId: string;
    projectId: string;
    issueId: string;
    resolutionId: string;
  }>;
}

interface ResolutionResponse {
  id: string;
  organizationId: string;
  projectId: string;
  issueId: string;
  authorId: string;
  changeSummary: string;
  resolutionSteps: string;
  status:
    | "RECORDED"
    | "PENDING_VERIFICATION"
    | "VERIFIED"
    | "VERIFICATION_FAILED"
    | "WITHDRAWN";
  version: number;
  createdAt: string;
  updatedAt: string;
}

interface VerificationResponse {
  id: string;
  organizationId: string;
  projectId: string;
  resolutionId: string;
  verifierId: string;
  method: string;
  outcome: "SUCCESS" | "FAILURE";
  evidenceSummary: string;
  evidenceReference: string | null;
  verifiedAt: string;
  createdAt: string;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

async function getRouteIds(context: RouteContext) {
  const ids = await context.params;

  if (
    !isValidUuid(ids.organizationId) ||
    !isValidUuid(ids.projectId) ||
    !isValidUuid(ids.issueId) ||
    !isValidUuid(ids.resolutionId)
  ) {
    return null;
  }

  return ids;
}

export async function GET(
  _request: Request,
  context: RouteContext,
) {
  const ids = await getRouteIds(context);

  if (!ids) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, issue, and resolution IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const verifications = await backendRequest<VerificationResponse[]>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/resolutions/${ids.resolutionId}/verifications`,
      { accessToken },
    );

    return NextResponse.json(verifications, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "VERIFICATION_HISTORY_ERROR",
      "Unable to load verification history.",
    );
  }
}

export async function POST(
  request: Request,
  context: RouteContext,
) {
  const csrfFailure = await validateCsrfRequest(request);

  if (csrfFailure !== null) {
    return apiErrorResponse(
      403,
      csrfFailure,
      csrfFailure === "INVALID_ORIGIN"
        ? "The request origin is not allowed."
        : "The request security token is missing or invalid.",
    );
  }

  const ids = await getRouteIds(context);

  if (!ids) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, issue, and resolution IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  let body: unknown;

  try {
    body = await request.json();
  } catch {
    return apiErrorResponse(
      400,
      "INVALID_REQUEST_BODY",
      "A valid JSON request body is required.",
    );
  }

  if (typeof body !== "object" || body === null) {
    return apiErrorResponse(
      400,
      "INVALID_VERIFICATION",
      "A valid method, outcome, and evidence summary are required.",
    );
  }

  const verificationBody = body as Record<string, unknown>;
  const evidenceReference = verificationBody.evidenceReference;

  if (
    typeof verificationBody.method !== "string" ||
    !verificationBody.method.trim() ||
    verificationBody.method.length > 80 ||
    (verificationBody.outcome !== "SUCCESS" &&
      verificationBody.outcome !== "FAILURE") ||
    typeof verificationBody.evidenceSummary !== "string" ||
    !verificationBody.evidenceSummary.trim() ||
    (evidenceReference !== undefined &&
      evidenceReference !== null &&
      (typeof evidenceReference !== "string" ||
        evidenceReference.length > 1000))
  ) {
    return apiErrorResponse(
      400,
      "INVALID_VERIFICATION",
      "A valid method, outcome, and evidence summary are required.",
    );
  }

  try {
    const resolution = await backendRequest<ResolutionResponse>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/resolutions/${ids.resolutionId}/verifications`,
      {
        method: "POST",
        accessToken,
        body: {
          method: verificationBody.method,
          outcome: verificationBody.outcome,
          evidenceSummary: verificationBody.evidenceSummary,
          evidenceReference: evidenceReference ?? null,
        },
      },
    );

    return NextResponse.json(resolution, {
      status: 200,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "VERIFICATION_SUBMIT_ERROR",
      "Unable to record this verification.",
    );
  }
}
