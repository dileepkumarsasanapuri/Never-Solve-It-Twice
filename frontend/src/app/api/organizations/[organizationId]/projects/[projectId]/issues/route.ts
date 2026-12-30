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

type IssueStatus =
  | "OPEN"
  | "ANALYSIS_QUEUED"
  | "ANALYZING"
  | "RESOLVED"
  | "CLOSED"
  | "REOPENED";

interface IssueResponse {
  id: string;
  organizationId: string;
  projectId: string;
  createdBy: string;
  title: string;
  description: string;
  component: string | null;
  errorSignature: string | null;
  environment: string | null;
  affectedVersion: string | null;
  status: IssueStatus;
  version: number;
  createdAt: string;
  updatedAt: string;
}

interface CreateIssueRequest {
  title: string;
  description: string;
  component?: string | null;
  errorSignature?: string | null;
  environment?: string | null;
  affectedVersion?: string | null;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function isOptionalString(
  value: unknown,
  maxLength?: number,
): boolean {
  return (
    value === undefined ||
    value === null ||
    (typeof value === "string" &&
      (maxLength === undefined || value.length <= maxLength))
  );
}

function isCreateIssueRequest(
  value: unknown,
): value is CreateIssueRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.title === "string" &&
    candidate.title.trim().length > 0 &&
    candidate.title.length <= 200 &&
    typeof candidate.description === "string" &&
    candidate.description.trim().length > 0 &&
    isOptionalString(candidate.component, 150) &&
    isOptionalString(candidate.errorSignature) &&
    isOptionalString(candidate.environment) &&
    isOptionalString(candidate.affectedVersion, 150)
  );
}

async function getRouteIds(context: RouteContext) {
  const { organizationId, projectId } = await context.params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    return null;
  }

  return { organizationId, projectId };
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

  const query = new URLSearchParams({
    page: String(page),
    size: String(size),
  });

  try {
    const issues = await backendRequest<PageResponse<IssueResponse>>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues?${query.toString()}`,
      { accessToken },
    );

    return NextResponse.json(issues, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_LIST_ERROR",
      "Unable to load project issues.",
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
      "INVALID_REQUEST",
      "A valid JSON request body is required.",
    );
  }

  if (!isCreateIssueRequest(body)) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Provide a title and description. Check the optional field lengths.",
    );
  }

  try {
    const issue = await backendRequest<IssueResponse>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues`,
      {
        method: "POST",
        accessToken,
        body: {
          title: body.title.trim(),
          description: body.description.trim(),
          component: body.component?.trim() || null,
          errorSignature: body.errorSignature?.trim() || null,
          environment: body.environment?.trim() || null,
          affectedVersion: body.affectedVersion?.trim() || null,
        },
      },
    );

    return NextResponse.json(issue, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_CREATE_ERROR",
      "Unable to create the issue.",
    );
  }
}
