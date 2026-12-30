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
    learningId: string;
  }>;
}

interface VerificationProvenance {
  verifierId: string;
  method: string;
  outcome: string;
  verifiedAt: string;
}

interface ReviewProvenance {
  reviewerId: string;
  action: string;
  comments: string;
  proposalRevision: number;
  createdAt: string;
}

interface LearningDetail {
  id: string;
  problem: string;
  symptoms: string;
  component: string;
  rootCause: string;
  resolutionSteps: string;
  preconditions: string | null;
  affectedVersions: string[];
  verification: string;
  limitations: string | null;
  rollback: string | null;
  tags: string[];
  lifecycleStatus: string;
  indexingStatus: string;
  revision: number;
  indexedAt: string;
  provenance: {
    proposerId: string;
    approvedBy: string;
    approvedAt: string;
    sourceIssue: {
      id: string;
      title: string;
      component: string | null;
      affectedVersion: string | null;
    };
    sourceResolution: {
      id: string;
      authorId: string;
      changeSummary: string;
      status: string;
    };
    verifications: VerificationProvenance[];
    reviews: ReviewProvenance[];
  };
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

export async function GET(_request: Request, context: RouteContext) {
  const { organizationId, projectId, learningId } = await context.params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(learningId)
  ) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization, project, and learning IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  try {
    const learning = await backendRequest<LearningDetail>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learnings/${learningId}`,
      { accessToken },
    );

    return NextResponse.json(learning, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "KNOWLEDGE_DETAIL_ERROR",
      "Unable to load this knowledge entry.",
    );
  }
}
