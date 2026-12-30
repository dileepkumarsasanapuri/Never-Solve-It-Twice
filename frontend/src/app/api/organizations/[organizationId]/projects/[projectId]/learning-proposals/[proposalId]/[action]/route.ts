import { NextResponse } from "next/server";
import { validateCsrfRequest } from "@/lib/server/csrf";
import { backendRequest } from "@/lib/server/api-client";
import { isValidIfMatchVersion } from "@/features/learning-proposals/if-match";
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
    proposalId: string;
    action: string;
  }>;
}

const allowedActions = [
  "submit",
  "approve",
  "request-changes",
  "reject",
  "revoke",
  "retry-indexing",
  "reindex",
  "supersede",
] as const;

type ReviewAction = "approve" | "request-changes" | "reject" | "revoke";

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export async function POST(request: Request, context: RouteContext) {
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

  const { organizationId, projectId, proposalId, action } =
    await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(proposalId)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, and proposal IDs are required.",
    );
  }

  if (!allowedActions.includes(action as (typeof allowedActions)[number])) {
    return apiErrorResponse(
      404,
      "UNKNOWN_LEARNING_PROPOSAL_ACTION",
      "This learning proposal action is not supported.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  const backendUrl =
    `/api/v1/organizations/${organizationId}/projects/${projectId}` +
    `/learning-proposals/${proposalId}/${action}`;

  if (action === "submit") {
    try {
      const result = await backendRequest<unknown>(backendUrl, {
        method: "POST",
        accessToken,
      });

      return NextResponse.json(result, {
        status: 200,
        headers: { "Cache-Control": "no-store" },
      });
    } catch (error) {
      return backendErrorResponse(
        error,
        "LEARNING_PROPOSAL_SUBMIT_ERROR",
        "Unable to submit this learning proposal.",
      );
    }
  }

  if (action === "retry-indexing" || action === "reindex") {
    const ifMatch = request.headers.get("If-Match");

    if (!isValidIfMatchVersion(ifMatch)) {
      return apiErrorResponse(
        428,
        "PRECONDITION_REQUIRED",
        "A valid proposal version is required.",
      );
    }

    try {
      const result = await backendRequest<unknown>(backendUrl, {
        method: "POST",
        accessToken,
        headers: {
          "If-Match": ifMatch,
        },
      });

      return NextResponse.json(result, {
        status: 202,
        headers: { "Cache-Control": "no-store" },
      });
    } catch (error) {
      return backendErrorResponse(
        error,
        action === "reindex"
          ? "LEARNING_PROPOSAL_REINDEX_ERROR"
          : "LEARNING_PROPOSAL_RETRY_ERROR",
        action === "reindex"
          ? "Unable to re-index this learning."
          : "Unable to retry indexing for this learning.",
      );
    }
  }

  if (action === "supersede") {
    const ifMatch = request.headers.get("If-Match");

    if (!isValidIfMatchVersion(ifMatch)) {
      return apiErrorResponse(
        428,
        "PRECONDITION_REQUIRED",
        "A valid proposal version is required.",
      );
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
      !isRecord(body) ||
      typeof body.replacementLearningId !== "string" ||
      !isValidUuid(body.replacementLearningId) ||
      typeof body.comments !== "string"
    ) {
      return apiErrorResponse(
        400,
        "INVALID_SUPERSESSION",
        "Provide a valid replacement learning ID and comments.",
      );
    }

    const comments = body.comments.trim();

    if (!comments || comments.length > 5000) {
      return apiErrorResponse(
        400,
        "INVALID_SUPERSESSION",
        "Supersession comments are required and must be 5000 characters or fewer.",
      );
    }

    if (body.replacementLearningId.toLowerCase() === proposalId.toLowerCase()) {
      return apiErrorResponse(
        400,
        "INVALID_SUPERSESSION",
        "A learning cannot supersede itself.",
      );
    }

    try {
      const result = await backendRequest<unknown>(backendUrl, {
        method: "POST",
        accessToken,
        headers: {
          "If-Match": ifMatch,
        },
        body: {
          replacementLearningId: body.replacementLearningId,
          comments,
        },
      });

      return NextResponse.json(result, {
        status: 200,
        headers: { "Cache-Control": "no-store" },
      });
    } catch (error) {
      return backendErrorResponse(
        error,
        "LEARNING_PROPOSAL_SUPERSEDE_ERROR",
        "Unable to supersede this learning.",
      );
    }
  }

  const reviewAction = action as ReviewAction;
  const ifMatch = request.headers.get("If-Match");

  if (!isValidIfMatchVersion(ifMatch)) {
    return apiErrorResponse(
      428,
      "PRECONDITION_REQUIRED",
      "A valid proposal version is required.",
    );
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

  if (!isRecord(body) || typeof body.comments !== "string") {
    return apiErrorResponse(
      400,
      "INVALID_REVIEW",
      "Review comments must be provided as text.",
    );
  }

  const comments = body.comments.trim();

  if (comments.length > 5000) {
    return apiErrorResponse(
      400,
      "INVALID_REVIEW",
      "Review comments must be 5000 characters or fewer.",
    );
  }

  try {
    const result = await backendRequest<unknown>(backendUrl, {
      method: "POST",
      accessToken,
      headers: {
        "If-Match": ifMatch,
      },
      body: { comments },
    });

    return NextResponse.json(result, {
      status: reviewAction === "approve" ? 202 : 200,
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "LEARNING_PROPOSAL_REVIEW_ERROR",
      "Unable to complete this review action.",
    );
  }
}
