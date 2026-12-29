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

  try {
    const resolution = await backendRequest<unknown>(
      `/api/v1/organizations/${ids.organizationId}/projects/${ids.projectId}/issues/${ids.issueId}/resolutions/${ids.resolutionId}/submit-for-verification`,
      {
        method: "POST",
        accessToken,
      },
    );

    return NextResponse.json(resolution, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "SUBMIT_FOR_VERIFICATION_ERROR",
      "Unable to submit this resolution for verification.",
    );
  }
}
