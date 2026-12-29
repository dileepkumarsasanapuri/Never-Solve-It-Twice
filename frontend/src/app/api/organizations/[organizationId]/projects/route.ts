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
  }>;
}

type ProjectRole =
  | "PROJECT_MAINTAINER"
  | "PROJECT_CONTRIBUTOR"
  | "PROJECT_VIEWER";

type ProjectStatus = "ACTIVE" | "ARCHIVED";

interface ProjectSummaryResponse {
  id: string;
  organizationId: string;
  name: string;
  slug: string;
  description: string | null;
  role: ProjectRole;
  canReview: boolean;
  status: ProjectStatus;
  createdAt: string;
}

interface ProjectResponse {
  id: string;
  organizationId: string;
  name: string;
  slug: string;
  description: string | null;
  createdBy: string;
  status: ProjectStatus;
  createdAt: string;
}

interface CreateProjectRequest {
  name: string;
  slug: string;
  description?: string | null;
}

function isValidOrganizationId(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function isCreateProjectRequest(
  value: unknown,
): value is CreateProjectRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  const validDescription =
    candidate.description === undefined ||
    candidate.description === null ||
    (typeof candidate.description === "string" &&
      candidate.description.length <= 2000);

  return (
    typeof candidate.name === "string" &&
    candidate.name.trim().length > 0 &&
    candidate.name.length <= 150 &&
    typeof candidate.slug === "string" &&
    candidate.slug.length <= 100 &&
    /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(candidate.slug) &&
    validDescription
  );
}

async function getOrganizationId(
  context: RouteContext,
): Promise<string | null> {
  const { organizationId } = await context.params;

  return isValidOrganizationId(organizationId)
    ? organizationId
    : null;
}

export async function GET(
  _request: Request,
  context: RouteContext,
) {
  const organizationId = await getOrganizationId(context);

  if (!organizationId) {
    return apiErrorResponse(
      400,
      "INVALID_ORGANIZATION_ID",
      "A valid organization ID is required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const projects =
      await backendRequest<ProjectSummaryResponse[]>(
        `/api/v1/organizations/${organizationId}/projects`,
        { accessToken },
      );

    return NextResponse.json(projects, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "PROJECT_LIST_ERROR",
      "Unable to load projects.",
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

  const organizationId = await getOrganizationId(context);

  if (!organizationId) {
    return apiErrorResponse(
      400,
      "INVALID_ORGANIZATION_ID",
      "A valid organization ID is required.",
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

  if (!isCreateProjectRequest(body)) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Provide a valid project name, URL-safe slug, and description.",
    );
  }

  try {
    const project = await backendRequest<ProjectResponse>(
      `/api/v1/organizations/${organizationId}/projects`,
      {
        method: "POST",
        accessToken,
        body: {
          name: body.name.trim(),
          slug: body.slug,
          description: body.description?.trim() || null,
        },
      },
    );

    return NextResponse.json(project, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "PROJECT_CREATE_ERROR",
      "Unable to create the project.",
    );
  }
}
