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
    issueId: string;
  }>;
}

type ResolutionStatus =
  | "RECORDED"
  | "PENDING_VERIFICATION"
  | "VERIFIED"
  | "VERIFICATION_FAILED"
  | "WITHDRAWN";

interface ResolutionResponse {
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

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

async function getRouteIds(context: RouteContext) {
  const { organizationId, projectId, issueId } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(issueId)
  ) {
    return null;
  }

  return { organizationId, projectId, issueId };
}

export async function GET(
  request: Request,
  context: RouteContext,
) {
  const ids = await getRouteIds(context);

  if (!ids) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, and issue IDs are required.",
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

  const query = new URLSearchParams({
    page: String(page),
    size: String(size),
  });

  try {
    const resolutions = await backendRequest<PageResponse<ResolutionResponse>>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/resolutions?${query.toString()}`,
      { accessToken },
    );

    return NextResponse.json(resolutions, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "RESOLUTION_HISTORY_ERROR",
      "Unable to load resolutions.",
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
      "Valid organization, project, and issue IDs are required.",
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
    typeof body !== "object" ||
    body === null ||
    !("changeSummary" in body) ||
    !("resolutionSteps" in body) ||
    typeof body.changeSummary !== "string" ||
    typeof body.resolutionSteps !== "string" ||
    !body.changeSummary.trim() ||
    !body.resolutionSteps.trim()
  ) {
    return apiErrorResponse(
      400,
      "INVALID_RESOLUTION",
      "A change summary and resolution steps are required.",
    );
  }

  try {
    const resolution = await backendRequest<ResolutionResponse>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/resolutions`,
      {
        method: "POST",
        accessToken,
        body: {
          changeSummary: body.changeSummary,
          resolutionSteps: body.resolutionSteps,
        },
      },
    );

    return NextResponse.json(resolution, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "RESOLUTION_CREATE_ERROR",
      "Unable to record this resolution.",
    );
  }
}
