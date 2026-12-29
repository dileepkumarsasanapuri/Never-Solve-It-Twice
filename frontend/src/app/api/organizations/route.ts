import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import { backendRequest } from "@/lib/server/api-client";
import {
  apiErrorResponse,
  backendErrorResponse,
  getAccessToken,
  unauthenticatedResponse,
} from "@/lib/server/api-route-utils";

interface OrganizationSummaryResponse {
  id: string;
  name: string;
  slug: string;
  role: "ORG_OWNER" | "ORG_ADMIN" | "ORG_MEMBER";
}

interface OrganizationResponse {
  id: string;
  name: string;
  slug: string;
  createdBy: string;
  createdAt: string;
}

interface CreateOrganizationRequest {
  name: string;
  slug: string;
}

function isCreateOrganizationRequest(
  value: unknown,
): value is CreateOrganizationRequest {
  if (typeof value !== "object" || value === null) {
    return false;
  }

  const candidate = value as Record<string, unknown>;

  return (
    typeof candidate.name === "string" &&
    candidate.name.trim().length > 0 &&
    candidate.name.length <= 150 &&
    typeof candidate.slug === "string" &&
    candidate.slug.length <= 100 &&
    /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(candidate.slug)
  );
}

export async function GET() {
  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const organizations =
      await backendRequest<OrganizationSummaryResponse[]>(
        "/api/v1/organizations",
        { accessToken },
      );

    return NextResponse.json(organizations, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ORGANIZATION_LIST_ERROR",
      "Unable to load your organizations.",
    );
  }
}

export async function POST(request: Request) {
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

  if (!isCreateOrganizationRequest(body)) {
    return apiErrorResponse(
      400,
      "VALIDATION_ERROR",
      "Provide a valid organization name and URL-safe slug.",
    );
  }

  try {
    const organization =
      await backendRequest<OrganizationResponse>(
        "/api/v1/organizations",
        {
          method: "POST",
          accessToken,
          body: {
            name: body.name.trim(),
            slug: body.slug,
          },
        },
      );

    return NextResponse.json(organization, {
      status: 201,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "ORGANIZATION_CREATE_ERROR",
      "Unable to create the organization.",
    );
  }
}
