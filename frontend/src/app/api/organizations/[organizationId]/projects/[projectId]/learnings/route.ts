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
  }>;
}

interface KnowledgeSearchResult {
  id: string;
  revision: number;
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
  indexedAt: string;
}

interface KnowledgePageResponse {
  content: KnowledgeSearchResult[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
  empty: boolean;
  numberOfElements: number;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function parseInteger(value: string | null, fallback: number): number | null {
  if (value === null) return fallback;
  if (!/^\d+$/.test(value)) return null;

  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

export async function GET(request: Request, context: RouteContext) {
  const { organizationId, projectId } = await context.params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    return apiErrorResponse(
      400,
      "INVALID_ROUTE_IDS",
      "Valid organization and project IDs are required.",
    );
  }

  const accessToken = await getAccessToken();

  if (!accessToken) {
    return unauthenticatedResponse();
  }

  const incoming = new URL(request.url).searchParams;
  const page = parseInteger(incoming.get("page"), 0);
  const size = parseInteger(incoming.get("size"), 10);

  if (page === null || size === null || size < 1 || size > 50) {
    return apiErrorResponse(
      400,
      "INVALID_PAGINATION",
      "Page must be non-negative and page size must be between 1 and 50.",
    );
  }

  const q = incoming.get("q")?.trim() ?? "";
  const component = incoming.get("component")?.trim() ?? "";
  const tag = incoming.get("tag")?.trim() ?? "";

  if (q.length > 500 || component.length > 150 || tag.length > 50) {
    return apiErrorResponse(
      400,
      "INVALID_FILTER",
      "Search and filter values exceed the allowed length.",
    );
  }

  const query = new URLSearchParams({
    page: String(page),
    size: String(size),
  });

  if (q) query.set("q", q);
  if (component) query.set("component", component);
  if (tag) query.set("tag", tag);

  try {
    const result = await backendRequest<KnowledgePageResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learnings?${query.toString()}`,
      { accessToken },
    );

    return NextResponse.json(result, {
      headers: { "Cache-Control": "no-store" },
    });
  } catch (error) {
    return backendErrorResponse(
      error,
      "KNOWLEDGE_LIST_ERROR",
      "Unable to load project knowledge.",
    );
  }
}
