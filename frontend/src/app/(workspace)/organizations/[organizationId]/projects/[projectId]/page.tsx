import Link from "next/link";
import { io } from "next/cache";
import { notFound, redirect } from "next/navigation";
import { BackendApiError, backendRequest } from "@/lib/server/api-client";
import { getAuthCookies } from "@/lib/server/auth-cookies";
import { AddProjectMemberForm } from "@/features/projects/components/add-project-member-form";
import { UpdateProjectMemberForm } from "@/features/projects/components/update-project-member-form";
import { CreateIssueForm } from "@/features/issues/components/create-issue-form";
import { LearningProposalsSection } from "@/features/learning-proposals/components/learning-proposals-section";
import { KnowledgeBrowser } from "@/features/knowledge/components/knowledge-browser";
import { requireAuthenticatedUser } from "@/lib/server/session";
import {
  DEFAULT_PAGE_SIZE,
  MAX_PAGE_SIZE,
  parseNonNegativeInt,
  type PageResponse,
} from "@/lib/pagination";

export const instant = false;

export const metadata = {
  title: "Project | Never Solve It Twice",
};

type OrganizationRole = "ORG_OWNER" | "ORG_ADMIN" | "ORG_MEMBER";

type ProjectRole =
  | "PROJECT_MAINTAINER"
  | "PROJECT_CONTRIBUTOR"
  | "PROJECT_VIEWER";

type ProjectStatus = "ACTIVE" | "ARCHIVED";

type IssueStatus =
  | "OPEN"
  | "ANALYSIS_QUEUED"
  | "ANALYZING"
  | "RESOLVED"
  | "CLOSED"
  | "REOPENED";

interface ProjectIssue {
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

interface OrganizationSummary {
  id: string;
  name: string;
  slug: string;
  role: OrganizationRole;
}

interface ProjectSummary {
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

interface ProjectMember {
  projectId: string;
  userId: string;
  email: string;
  role: ProjectRole;
  canReview: boolean;
  createdAt: string;
}

interface ProjectLearningProposal {
  id: string;
  organizationId: string;
  projectId: string;
  sourceResolutionId: string;
  proposerId: string;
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
  version: number;
  supersedesLearningId?: string | null;
  supersededByLearningId?: string | null;
  createdAt: string;
  updatedAt: string;
}

interface PageProps {
  params: Promise<{
    organizationId: string;
    projectId: string;
  }>;
  searchParams: Promise<{
    issuesPage?: string | string[];
    proposalsPage?: string | string[];
  }>;
}

function firstParam(value: string | string[] | undefined): string | null {
  if (Array.isArray(value)) return value[0] ?? null;
  return value ?? null;
}

function buildProjectPageHref(
  organizationId: string,
  projectId: string,
  issuesPage: number,
  proposalsPage: number,
): string {
  const query = new URLSearchParams();
  if (issuesPage > 0) query.set("issuesPage", String(issuesPage));
  if (proposalsPage > 0) query.set("proposalsPage", String(proposalsPage));
  const suffix = query.toString();
  return `/organizations/${organizationId}/projects/${projectId}${suffix ? `?${suffix}` : ""}`;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function issueStatusLabel(status: IssueStatus): string {
  return status.replaceAll("_", " ").toLowerCase();
}

function projectRoleLabel(role: ProjectRole): string {
  return role.replace("PROJECT_", "").toLowerCase();
}

function ErrorMessage({ message }: { message: string }) {
  return (
    <div
      role="alert"
      className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
    >
      {message}
    </div>
  );
}

async function ProjectDetails({
  organizationId,
  projectId,
  issuesPage,
  proposalsPage,
}: {
  organizationId: string;
  projectId: string;
  issuesPage: number;
  proposalsPage: number;
}) {
  await io();

  const { accessToken } = await getAuthCookies();

  if (!accessToken) {
    redirect("/login");
  }

  const currentUser = await requireAuthenticatedUser();

  let organizations: OrganizationSummary[];

  try {
    organizations = await backendRequest<OrganizationSummary[]>(
      "/api/v1/organizations",
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    return (
      <ErrorMessage
        message={
          error instanceof BackendApiError
            ? error.message
            : "Unable to load your organizations."
        }
      />
    );
  }

  const organization = organizations.find(
    (item) => item.id === organizationId,
  );

  if (!organization) {
    notFound();
  }

  let projects: ProjectSummary[];

  try {
    projects = await backendRequest<ProjectSummary[]>(
      `/api/v1/organizations/${organizationId}/projects`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    return (
      <section>
        <Link
          href={`/organizations/${organizationId}`}
          className="text-sm font-medium text-primary hover:underline"
        >
          Back to organization
        </Link>
        <div className="mt-8">
          <ErrorMessage
            message={
              error instanceof BackendApiError
                ? error.message
                : "Unable to load your projects."
            }
          />
        </div>
      </section>
    );
  }

  const project = projects.find((item) => item.id === projectId);

  if (!project) {
    notFound();
  }

  let members: ProjectMember[] = [];
  let membersError: string | null = null;

  try {
    members = await backendRequest<ProjectMember[]>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/members`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    if (error instanceof BackendApiError && error.status === 404) {
      notFound();
    }

    membersError =
      error instanceof BackendApiError
        ? error.message
        : "Unable to load project members.";
  }

  let issuesPageData: PageResponse<ProjectIssue> | null = null;
  let issuesError: string | null = null;

  try {
    issuesPageData = await backendRequest<PageResponse<ProjectIssue>>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/issues?page=${issuesPage}&size=${DEFAULT_PAGE_SIZE}`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    if (error instanceof BackendApiError && error.status === 404) {
      notFound();
    }

    issuesError =
      error instanceof BackendApiError
        ? error.message
        : "Unable to load project issues.";
  }

  const issues = issuesPageData?.content ?? [];

  let proposalsPageData: PageResponse<ProjectLearningProposal> | null = null;
  let proposalsError: string | null = null;

  try {
    proposalsPageData = await backendRequest<
      PageResponse<ProjectLearningProposal>
    >(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals?page=${proposalsPage}&size=${DEFAULT_PAGE_SIZE}`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    if (error instanceof BackendApiError && error.status === 404) {
      notFound();
    }

    proposalsError =
      error instanceof BackendApiError
        ? error.message
        : "Unable to load learning proposals.";
  }

  const proposals = proposalsPageData?.content ?? [];

  let eligibleReplacements: ProjectLearningProposal[] | undefined;

  if (project.canReview && project.status === "ACTIVE" && !proposalsError) {
    try {
      const eligiblePage = await backendRequest<
        PageResponse<ProjectLearningProposal>
      >(
        `/api/v1/organizations/${organizationId}/projects/${projectId}/learning-proposals?page=0&size=${MAX_PAGE_SIZE}&eligibleForSupersede=true`,
        { accessToken },
      );
      eligibleReplacements = eligiblePage.content;
    } catch {
      // Fallback to filtering the current page inside LearningProposalsSection.
    }
  }

  return (
    <section aria-labelledby="project-heading">
      <nav
        aria-label="Breadcrumb"
        className="flex flex-wrap items-center gap-2 text-sm text-secondary"
      >
        <Link
          href="/organizations"
          className="hover:text-primary hover:underline"
        >
          Organizations
        </Link>
        <span aria-hidden="true">/</span>
        <Link
          href={`/organizations/${organizationId}`}
          className="hover:text-primary hover:underline"
        >
          {organization.name}
        </Link>
        <span aria-hidden="true">/</span>
        <span className="text-foreground">{project.name}</span>
      </nav>

      <div className="mt-8 max-w-3xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
          Project
        </p>

        <h1
          id="project-heading"
          className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl"
        >
          {project.name}
        </h1>

        <div className="mt-3 flex flex-wrap items-center gap-3">
          <span className="font-mono text-xs text-muted">
            {project.slug}
          </span>
          <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
            {projectRoleLabel(project.role)}
          </span>
          {project.canReview ? (
            <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
              Reviewer
            </span>
          ) : null}
        </div>

        {project.description ? (
          <p className="mt-5 max-w-2xl text-sm leading-7 text-secondary">
            {project.description}
          </p>
        ) : null}
      </div>

      <div className="mt-12 max-w-4xl border-t border-border pt-8">
        <div>
          <h2 className="text-lg font-semibold tracking-tight">
            Issues
          </h2>
          <p className="mt-2 text-sm leading-6 text-secondary">
            Capture problems and their technical context so the team can
            investigate and preserve what it learns.
          </p>
        </div>

        {project.status !== "ACTIVE" ? (
          <p className="mt-5 text-sm text-muted">
            This project is archived. New issues cannot be created.
          </p>
        ) : project.role === "PROJECT_VIEWER" ? (
          <p className="mt-5 text-sm text-muted">
            Project viewers have read-only access and cannot create issues.
          </p>
        ) : (
          <div className="mt-6 rounded-xl border border-border bg-surface p-5 sm:p-6">
            <h3 className="text-base font-semibold tracking-tight">
              Report an issue
            </h3>
            <p className="mb-5 mt-2 text-sm text-secondary">
              Add the observed behaviour and any useful diagnostic context.
            </p>
            <CreateIssueForm
              organizationId={organizationId}
              projectId={projectId}
            />
          </div>
        )}

        <div className="mt-8">
          <div className="flex flex-wrap items-baseline justify-between gap-3">
            <h3 className="text-base font-semibold tracking-tight">
              Reported issues
            </h3>
            <p className="text-sm text-muted">
              {issuesError || !issuesPageData
                ? "Unavailable"
                : `${issuesPageData.totalElements} ${issuesPageData.totalElements === 1 ? "issue" : "issues"}`}
            </p>
          </div>

          {issuesError ? (
            <div className="mt-5">
              <ErrorMessage message={issuesError} />
            </div>
          ) : issues.length === 0 ? (
            <p className="mt-5 rounded-lg border border-dashed border-border px-5 py-8 text-center text-sm text-secondary">
              No issues have been reported for this project yet.
            </p>
          ) : (
            <>
              <ul className="mt-5 divide-y divide-border border-y border-border">
                {issues.map((issue) => (
                  <li key={issue.id} className="py-5">
                    <Link
                      href={`/organizations/${organizationId}/projects/${projectId}/issues/${issue.id}`}
                      className="group block rounded-md focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-focus"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-3">
                        <h4 className="text-sm font-semibold group-hover:text-primary group-hover:underline">
                          {issue.title}
                        </h4>
                        <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                          {issueStatusLabel(issue.status)}
                        </span>
                      </div>

                      <p className="mt-2 line-clamp-2 text-sm leading-6 text-secondary">
                        {issue.description}
                      </p>

                      <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2 text-xs text-muted">
                        {issue.component ? (
                          <span>
                            Component: {issue.component}
                          </span>
                        ) : null}
                        {issue.affectedVersion ? (
                          <span>
                            Version: {issue.affectedVersion}
                          </span>
                        ) : null}
                        <span>
                          Created{" "}
                          {new Date(issue.createdAt).toLocaleDateString()}
                        </span>
                      </div>
                    </Link>
                  </li>
                ))}
              </ul>

              {issuesPageData && issuesPageData.totalPages > 1 ? (
                <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
                  <p className="text-sm text-secondary">
                    Page {issuesPageData.number + 1} of{" "}
                    {issuesPageData.totalPages}
                  </p>

                  <div className="flex gap-2">
                    {issuesPageData.first ? (
                      <span className="cursor-not-allowed rounded-lg border border-border px-4 py-2 text-sm font-medium opacity-50">
                        Previous
                      </span>
                    ) : (
                      <Link
                        href={buildProjectPageHref(
                          organizationId,
                          projectId,
                          issuesPageData.number - 1,
                          proposalsPage,
                        )}
                        className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background"
                      >
                        Previous
                      </Link>
                    )}

                    {issuesPageData.last ? (
                      <span className="cursor-not-allowed rounded-lg border border-border px-4 py-2 text-sm font-medium opacity-50">
                        Next
                      </span>
                    ) : (
                      <Link
                        href={buildProjectPageHref(
                          organizationId,
                          projectId,
                          issuesPageData.number + 1,
                          proposalsPage,
                        )}
                        className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background"
                      >
                        Next
                      </Link>
                    )}
                  </div>
                </div>
              ) : null}
            </>
          )}
        </div>
      </div>

      {proposalsError ? (
        <div className="mt-12 max-w-4xl border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Learning proposals
          </h2>
          <div className="mt-5">
            <ErrorMessage message={proposalsError} />
          </div>
        </div>
      ) : (
        <LearningProposalsSection
          organizationId={organizationId}
          projectId={projectId}
          proposals={proposals}
          totalCount={proposalsPageData?.totalElements ?? proposals.length}
          eligibleReplacements={eligibleReplacements}
          pagination={
            proposalsPageData && proposalsPageData.totalPages > 1 ? (
              <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
                <p className="text-sm text-secondary">
                  Page {proposalsPageData.number + 1} of{" "}
                  {proposalsPageData.totalPages}
                </p>

                <div className="flex gap-2">
                  {proposalsPageData.first ? (
                    <span className="cursor-not-allowed rounded-lg border border-border px-4 py-2 text-sm font-medium opacity-50">
                      Previous
                    </span>
                  ) : (
                    <Link
                      href={buildProjectPageHref(
                        organizationId,
                        projectId,
                        issuesPage,
                        proposalsPageData.number - 1,
                      )}
                      className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background"
                    >
                      Previous
                    </Link>
                  )}

                  {proposalsPageData.last ? (
                    <span className="cursor-not-allowed rounded-lg border border-border px-4 py-2 text-sm font-medium opacity-50">
                      Next
                    </span>
                  ) : (
                    <Link
                      href={buildProjectPageHref(
                        organizationId,
                        projectId,
                        issuesPage,
                        proposalsPageData.number + 1,
                      )}
                      className="rounded-lg border border-border px-4 py-2 text-sm font-medium hover:bg-background"
                    >
                      Next
                    </Link>
                  )}
                </div>
              </div>
            ) : null
          }
          currentUserId={currentUser.userId}
          canReview={project.canReview}
          projectActive={project.status === "ACTIVE"}
        />
      )}

      <KnowledgeBrowser
        organizationId={organizationId}
        projectId={projectId}
      />
      {project.status === "ACTIVE" &&
      (organization.role === "ORG_OWNER" ||
        organization.role === "ORG_ADMIN" ||
        project.role === "PROJECT_MAINTAINER") ? (
        <div className="mt-12 max-w-3xl border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Add a project member
          </h2>
          <p className="mt-2 mb-5 text-sm leading-6 text-secondary">
            Add an existing member of this organization to the project.
          </p>
          <AddProjectMemberForm
            organizationId={organizationId}
            projectId={projectId}
            canGrantReviewerPermission={
              organization.role === "ORG_OWNER" ||
              organization.role === "ORG_ADMIN"
            }
          />
        </div>
      ) : null}

      <div className="mt-12 max-w-3xl border-t border-border pt-8">
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h2 className="text-lg font-semibold tracking-tight">
            Project members
          </h2>
          <p className="text-sm text-muted">
            {membersError
              ? "Unavailable"
              : `${members.length} ${members.length === 1 ? "member" : "members"}`}
          </p>
        </div>

        {membersError ? (
          <div className="mt-5">
            <ErrorMessage message={membersError} />
          </div>
        ) : members.length === 0 ? (
          <p className="mt-5 text-sm text-secondary">
            No project members found.
          </p>
        ) : (
          <ul className="mt-5 divide-y divide-border border-y border-border">
            {members.map((member) => (
              <li
                key={member.userId}
                className="flex flex-col gap-3 py-4 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">
                    {member.email}
                  </p>
                  <p className="mt-1 font-mono text-xs text-muted">
                    {member.userId}
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                    {projectRoleLabel(member.role)}
                  </span>
                  {member.canReview ? (
                    <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                      Reviewer
                    </span>
                  ) : null}
                </div>

                {project.status === "ACTIVE" &&
                (organization.role === "ORG_OWNER" ||
                  organization.role === "ORG_ADMIN" ||
                  project.role === "PROJECT_MAINTAINER") ? (
                  <UpdateProjectMemberForm
                    organizationId={organizationId}
                    projectId={projectId}
                    userId={member.userId}
                    initialRole={member.role}
                    initialCanReview={member.canReview}
                    canManageReviewerPermission={
                      organization.role === "ORG_OWNER" ||
                      organization.role === "ORG_ADMIN"
                    }
                  />
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}

export default async function ProjectDetailPage({
  params,
  searchParams,
}: PageProps) {
  const { organizationId, projectId } = await params;

  if (!isValidUuid(organizationId) || !isValidUuid(projectId)) {
    notFound();
  }

  const resolvedSearchParams = await searchParams;
  const issuesPage =
    parseNonNegativeInt(firstParam(resolvedSearchParams.issuesPage), 0) ?? 0;
  const proposalsPage =
    parseNonNegativeInt(firstParam(resolvedSearchParams.proposalsPage), 0) ?? 0;

  return (
    <ProjectDetails
      organizationId={organizationId}
      projectId={projectId}
      issuesPage={issuesPage}
      proposalsPage={proposalsPage}
    />
  );
}
