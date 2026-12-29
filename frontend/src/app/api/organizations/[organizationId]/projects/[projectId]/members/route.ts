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
  }>;
}

interface AddProjectMemberBody {
  email?: unknown;
  role?: unknown;
  canReview?: unknown;
}

interface ProjectMemberResponse {
  projectId: string;
  userId: string;
  email: string;
  role: "PROJECT_MAINTAINER" | "PROJECT_CONTRIBUTOR" | "PROJECT_VIEWER";
  canReview: boolean;
  createdAt: string;
}

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const PROJECT_ROLES = [
  "PROJECT_MAINTAINER",
  "PROJECT_CONTRIBUTOR",
  "PROJECT_VIEWER",
] as const;

function isValidUuid(value: string): boolean {
  return UUID_PATTERN.test(value);
}

export async function POST(
  request: Request,
  context: RouteContext,
) {
  const csrfError = await validateCsrfRequest(request);

  if (csrfError) {
    return apiErrorResponse(
      403,
      csrfError,
      csrfError === "INVALID_ORIGIN"
        ? "The request origin is invalid."
        : "The request security token is missing or invalid.",
    );
  }

  const { organizationId, projectId } = await context.params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    return apiErrorResponse(
      400,
      "INVALID_RESOURCE_ID",
      "The organization or project ID is invalid.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  let body: AddProjectMemberBody;

  try {
    body = (await request.json()) as AddProjectMemberBody;
  } catch {
    return apiErrorResponse(
      400,
      "INVALID_REQUEST_BODY",
      "The request body must contain valid JSON.",
    );
  }

  const email =
    typeof body.email === "string" ? body.email.trim() : "";

  const role = body.role;
  const canReview = body.canReview ?? false;

  if (!email || email.length > 320 || !EMAIL_PATTERN.test(email)) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Enter a valid email address.",
      { email: "Enter a valid email address." },
    );
  }

  if (
    typeof role !== "string" ||
    !PROJECT_ROLES.includes(role as (typeof PROJECT_ROLES)[number])
  ) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Select a valid project role.",
      { role: "Select a valid project role." },
    );
  }

  if (typeof canReview !== "boolean") {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Reviewer permission must be true or false.",
      { canReview: "Invalid reviewer permission." },
    );
  }

  if (role === "PROJECT_VIEWER" && canReview) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Viewers cannot have reviewer permission.",
      { canReview: "Viewers cannot be reviewers." },
    );
  }

  try {
    const member = await backendRequest<ProjectMemberResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/members`,
      {
        method: "POST",
        accessToken,
        body: {
          email,
          role,
          canReview,
        },
      },
    );

    return NextResponse.json(member, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "PROJECT_MEMBER_CREATE_FAILED",
      "Unable to add the project member.",
    );
  }
}
