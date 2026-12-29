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

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

export async function GET(
  _request: Request,
  context: RouteContext,
) {
  const { organizationId, projectId, issueId } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(issueId)
  ) {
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
    const issue = await backendRequest<IssueResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/issues/${issueId}`,
      { accessToken },
    );

    return NextResponse.json(issue, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ISSUE_DETAIL_ERROR",
      "Unable to load the issue.",
    );
  }
}
