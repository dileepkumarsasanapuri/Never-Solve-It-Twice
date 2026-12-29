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
  }>;
}

type AnalysisStatus = "QUEUED" | "PROCESSING" | "COMPLETED" | "FAILED";

interface IssueAnalysisResponse {
  id: string;
  organizationId: string;
  projectId: string;
  issueId: string;
  requestedBy: string;
  status: AnalysisStatus;
  attemptNumber: number;
  provider: string | null;
  model: string | null;
  result: string | null;
  errorCode: string | null;
  errorMessage: string | null;
  startedAt: string | null;
  completedAt: string | null;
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
  _request: Request,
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

  try {
    const analyses = await backendRequest<IssueAnalysisResponse[]>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/analyses`,
      { accessToken },
    );

    return NextResponse.json(analyses, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_ANALYSIS_HISTORY_ERROR",
      "Unable to load investigation history.",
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

  try {
    const analysis = await backendRequest<IssueAnalysisResponse>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/analyses`,
      {
        method: "POST",
        accessToken,
      },
    );

    return NextResponse.json(analysis, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_ANALYSIS_REQUEST_ERROR",
      "Unable to request an investigation.",
    );
  }
}
