import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import { backendRequest } from "@/lib/server/api-client";
import { isValidIfMatchVersion } from "@/features/learning-proposals/if-match";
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
    proposalId: string;
  }>;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isNonBlankString(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0;
}

function isOptionalString(value: unknown): boolean {
  return value === undefined || value === null || typeof value === "string";
}

function isStringArray(value: unknown, maxLength: number): value is string[] {
  return (
    value === undefined ||
    (Array.isArray(value) &&
      value.every(
        (item) => isNonBlankString(item) && item.trim().length <= maxLength,
      ))
  );
}

export async function GET(_request: Request, context: RouteContext) {
  const { organizationId, projectId, proposalId } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(proposalId)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, and proposal IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const proposal = await backendRequest<unknown>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposalId}`,
      { accessToken },
    );

    return NextResponse.json(proposal, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "LEARNING_PROPOSAL_GET_ERROR",
      "Unable to load this learning proposal.",
    );
  }
}

export async function PATCH(request: Request, context: RouteContext) {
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

  const { organizationId, projectId, proposalId } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(proposalId)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, and proposal IDs are required.",
    );
  }

  const ifMatch = request.headers.get("If-Match");

  if (!isValidIfMatchVersion(ifMatch)) {
    return apiErrorResponse(
      428,
      "PRECONDITION_REQUIRED",
      "A valid proposal version is required.",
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

  if (
    !isRecord(body) ||
    !isNonBlankString(body.problem) ||
    !isNonBlankString(body.symptoms) ||
    !isNonBlankString(body.component) ||
    body.component.trim().length > 150 ||
    !isNonBlankString(body.rootCause) ||
    !isNonBlankString(body.resolutionSteps) ||
    !isNonBlankString(body.verification) ||
    !isOptionalString(body.preconditions) ||
    !isOptionalString(body.limitations) ||
    !isOptionalString(body.rollback) ||
    !isStringArray(body.affectedVersions, 150) ||
    !isStringArray(body.tags, 50)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_LEARNING_PROPOSAL",
      "Provide all required learning fields and valid optional fields.",
    );
  }

  try {
    const updated = await backendRequest<unknown>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals/${proposalId}`,
      {
        method: "PATCH",
        accessToken,
        headers: {
          "If-Match": ifMatch,
        },
        body: {
          problem: body.problem.trim(),
          symptoms: body.symptoms.trim(),
          component: body.component.trim(),
          rootCause: body.rootCause.trim(),
          resolutionSteps: body.resolutionSteps.trim(),
          preconditions:
            typeof body.preconditions === "string"
              ? body.preconditions.trim() || null
              : null,
          affectedVersions: body.affectedVersions ?? [],
          verification: body.verification.trim(),
          limitations:
            typeof body.limitations === "string"
              ? body.limitations.trim() || null
              : null,
          rollback:
            typeof body.rollback === "string"
              ? body.rollback.trim() || null
              : null,
          tags: body.tags ?? [],
        },
      },
    );

    return NextResponse.json(updated, {
      status: 200,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "LEARNING_PROPOSAL_UPDATE_ERROR",
      "Unable to update this learning proposal.",
    );
  }
}
