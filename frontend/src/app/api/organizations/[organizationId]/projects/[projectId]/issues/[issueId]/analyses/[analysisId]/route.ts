import { NextResponse } from "next/server";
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
    analysisId: string;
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

export async function GET(
  _request: Request,
  context: RouteContext,
) {
  const {
    organizationId,
    projectId,
    issueId,
    analysisId,
  } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(issueId) ||
    !isValidUuid(analysisId)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, issue, and analysis IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const analysis = await backendRequest<IssueAnalysisResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/issues/${issueId}/analyses/${analysisId}`,
      { accessToken },
    );

    return NextResponse.json(analysis, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_ANALYSIS_DETAIL_ERROR",
      "Unable to load the investigation.",
    );
  }
}
