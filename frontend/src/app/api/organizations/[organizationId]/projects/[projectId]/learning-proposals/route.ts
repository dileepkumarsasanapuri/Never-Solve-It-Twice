import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import { backendRequest } from "@/lib/server/api-client";
import {
  DEFAULT_PAGE,
  DEFAULT_PAGE_SIZE,
  MAX_PAGE_SIZE,
  parseNonNegativeInt,
  type PageResponse,
} from "@/lib/pagination";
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
  }>;
}

interface LearningProposalResponse {
  id: string;
  organizationId: string;
  projectId: string;
  sourceResolutionId: string;
  proposerId: string;
  problem: string;
  symptoms: string;
  component: string;
  rootCause: string;
  resolutionSteps: string;
  preconditions: string | null;
  affectedVersions: string[];
  verification: string;
  limitations: string | null;
  rollback: string | null;
  tags: string[];
  lifecycleStatus: string;
  indexingStatus: string;
  revision: number;
  version: number;
  createdAt: string;
  updatedAt: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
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
        (item) =>
          isNonBlankString(item) && item.trim().length <= maxLength,
      ))
  );
}

export async function POST(request: Request, context: RouteContext) {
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

  const { organizationId, projectId } = await context.params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization and project IDs are required.",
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

  if (!isRecord(body)) {
    return apiErrorResponse(
      400,
      "INVALID_LEARNING_PROPOSAL",
      "A valid learning proposal is required.",
    );
  }

  if (
    !isNonBlankString(body.sourceResolutionId) ||
    !isValidUuid(body.sourceResolutionId) ||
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
    const proposal = await backendRequest<LearningProposalResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals`,
      {
        method: "POST",
        accessToken,
        body: {
          sourceResolutionId: body.sourceResolutionId,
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

    return NextResponse.json(proposal, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "LEARNING_PROPOSAL_CREATE_ERROR",
      "Unable to create this learning proposal.",
    );
  }
}

export async function GET(
  request: Request,
  context: RouteContext,
) {
  const { organizationId, projectId } = await context.params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization and project IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  const incoming = new URL(request.url).searchParams;
  const page = parseNonNegativeInt(incoming.get("page"), DEFAULT_PAGE);
  const size = parseNonNegativeInt(incoming.get("size"), DEFAULT_PAGE_SIZE);

  if (page === null || size === null || size < 1 || size > MAX_PAGE_SIZE) {
    return apiErrorResponse(
      400,
      "INVALID_PAGINATION",
      "Page must be non-negative and page size must be between 1 and 50.",
    );
  }

  const rawEligible = incoming.get("eligibleForSupersede");
  if (rawEligible !== null && rawEligible !== "true" && rawEligible !== "false") {
    return apiErrorResponse(
      400,
      "INVALID_FILTER",
      "eligibleForSupersede must be true or false.",
    );
  }

  const query = new URLSearchParams({
    page: String(page),
    size: String(size),
  });
  if (rawEligible === "true") {
    query.set("eligibleForSupersede", "true");
  }

  try {
    const proposals = await backendRequest<
      PageResponse<LearningProposalResponse>
    >(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals?${query.toString()}`,
      { accessToken },
    );

    return NextResponse.json(proposals, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "LEARNING_PROPOSAL_LIST_ERROR",
      "Unable to load learning proposals.",
    );
  }
}
