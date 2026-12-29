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

interface OrganizationMemberResponse {
  organizationId: string;
  userId: string;
  email: string;
  role: "ORG_OWNER" | "ORG_ADMIN" | "ORG_MEMBER";
  createdAt: string;
}

interface AddOrganizationMemberRequest {
  email: string;
}

function isValidOrganizationId(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function isAddOrganizationMemberRequest(
  value: unknown,
): value is AddOrganizationMemberRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;
  const email = candidate.email;

  return (
    typeof email === "string" &&
    email.trim().length > 0 &&
    email.trim().length <= 320 &&
    /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())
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
    const members =
      await backendRequest<OrganizationMemberResponse[]>(
        `/api/v1/organizations/${organizationId}/members`,
        { accessToken },
      );

    return NextResponse.json(members, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ORGANIZATION_MEMBERS_ERROR",
      "Unable to load organization members.",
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

  if (!isAddOrganizationMemberRequest(body)) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Provide a valid email address.",
      { email: "Enter a valid email address." },
    );
  }

  try {
    const member =
      await backendRequest<OrganizationMemberResponse>(
        `/api/v1/organizations/${organizationId}/members`,
        {
          method: "POST",
          accessToken,
          body: {
            email: body.email.trim(),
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
      "ORGANIZATION_MEMBER_ADD_ERROR",
      "Unable to add the organization member.",
    );
  }
}
