import Link from "next/link";
import { io } from "next/cache";
import { notFound, redirect } from "next/navigation";
import { BackendApiError, backendRequest } from "@/lib/server/api-client";
import { getAuthCookies } from "@/lib/server/auth-cookies";
import { InvestigationPanel } from "@/features/issues/components/investigation-panel";
import { ResolutionPanel } from "@/features/issues/components/resolution-panel";

export const instant = false;

export const metadata = {
  title: "Issue | Never Solve It Twice",
};

type IssueStatus =
  | "OPEN"
  | "ANALYSIS_QUEUED"
  | "ANALYZING"
  | "RESOLVED"
  | "CLOSED"
  | "REOPENED";

interface OrganizationSummary {
  id: string;
  name: string;
  slug: string;
}

interface ProjectSummary {
  id: string;
  organizationId: string;
  name: string;
  slug: string;
  role: "PROJECT_MAINTAINER" | "PROJECT_CONTRIBUTOR" | "PROJECT_VIEWER";
  canReview: boolean;
  status: "ACTIVE" | "ARCHIVED";
}

interface AuthenticatedUserResponse {
  userId: string;
  authenticated: boolean;
}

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

interface PageProps {
  params: Promise<{
    organizationId: string;
    projectId: string;
    issueId: string;
  }>;
}

function isValidUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
    value,
  );
}

function formatStatus(status: IssueStatus): string {
  return status.replaceAll("_", " ").toLowerCase();
}

function formatDate(value: string): string {
  return new Date(value).toLocaleString();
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

function MetadataItem({
  label,
  value,
}: {
  label: string;
  value: string | null;
}) {
  return (
    <div className="border-b border-border py-4 last:border-b-0">
      <dt className="text-xs font-medium uppercase tracking-wide text-muted">
        {label}
      </dt>
      <dd className="mt-2 break-words text-sm text-foreground">
        {value || "Not provided"}
      </dd>
    </div>
  );
}

async function IssueDetails({
  organizationId,
  projectId,
  issueId,
}: {
  organizationId: string;
  projectId: string;
  issueId: string;
}) {
  await io();

  const { accessToken } = await getAuthCookies();

  if (!accessToken) {
    redirect("/login");
  }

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
            : "Unable to load organization details."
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

    if (error instanceof BackendApiError && error.status === 404) {
      notFound();
    }

    return (
      <ErrorMessage
        message={
          error instanceof BackendApiError
            ? error.message
            : "Unable to load project details."
        }
      />
    );
  }

  const project = projects.find((item) => item.id === projectId);

  if (!project) {
    notFound();
  }

  let currentUser: AuthenticatedUserResponse;

  try {
    currentUser = await backendRequest<AuthenticatedUserResponse>(
      "/api/v1/auth/me",
      { accessToken },
    );

    if (!currentUser.authenticated || !isValidUuid(currentUser.userId)) {
      redirect("/login");
    }
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    return (
      <ErrorMessage
        message={
          error instanceof BackendApiError
            ? error.message
            : "Unable to verify your session."
        }
      />
    );
  }

  let issue: IssueResponse;

  try {
    issue = await backendRequest<IssueResponse>(
      `/api/v1/organizations/${organizationId}/projects/${projectId}/issues/${issueId}`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    if (error instanceof BackendApiError && error.status === 404) {
      notFound();
    }

    return (
      <div className="max-w-3xl">
        <Link
          href={`/organizations/${organizationId}/projects/${projectId}`}
          className="text-sm font-medium text-primary hover:underline"
        >
          Back to project
        </Link>
        <div className="mt-6">
          <ErrorMessage
            message={
              error instanceof BackendApiError
                ? error.message
                : "Unable to load this issue."
            }
          />
        </div>
      </div>
    );
  }

  return (
    <section aria-labelledby="issue-heading">
      <nav
        aria-label="Breadcrumb"
        className="flex flex-wrap items-center gap-2 text-sm text-secondary"
      >
        <Link href="/organizations" className="hover:text-primary hover:underline">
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
        <Link
          href={`/organizations/${organizationId}/projects/${projectId}`}
          className="hover:text-primary hover:underline"
        >
          {project.name}
        </Link>
        <span aria-hidden="true">/</span>
        <span className="text-foreground">Issue</span>
      </nav>

      <div className="mt-8 max-w-4xl">
        <Link
          href={`/organizations/${organizationId}/projects/${projectId}`}
          className="text-sm font-medium text-primary hover:underline"
        >
          â† Back to project issues
        </Link>

        <div className="mt-8">
          <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
            Issue report
          </p>
          <div className="mt-3 flex flex-wrap items-center gap-3">
            <h1
              id="issue-heading"
              className="text-3xl font-semibold tracking-tight sm:text-4xl"
            >
              {issue.title}
            </h1>
            <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
              {formatStatus(issue.status)}
            </span>
          </div>
          <p className="mt-3 font-mono text-xs text-muted">
            {issue.id}
          </p>
        </div>

        <div className="mt-10 border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Description
          </h2>
          <p className="mt-4 whitespace-pre-wrap text-sm leading-7 text-secondary">
            {issue.description}
          </p>
        </div>

        <div className="mt-10 border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Technical context
          </h2>
          <dl className="mt-4 grid grid-cols-1 gap-x-10 sm:grid-cols-2">
            <MetadataItem label="Component" value={issue.component} />
            <MetadataItem label="Affected version" value={issue.affectedVersion} />
            <MetadataItem label="Error signature" value={issue.errorSignature} />
            <MetadataItem label="Environment" value={issue.environment} />
          </dl>
        </div>

        <div className="mt-10 border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Record details
          </h2>
          <dl className="mt-4 grid grid-cols-1 gap-x-10 sm:grid-cols-2">
            <MetadataItem label="Created" value={formatDate(issue.createdAt)} />
            <MetadataItem label="Last updated" value={formatDate(issue.updatedAt)} />
            <MetadataItem label="Record version" value={String(issue.version)} />
            <MetadataItem label="Created by" value={issue.createdBy} />
          </dl>
        </div>

        <InvestigationPanel
          organizationId={organizationId}
          projectId={projectId}
          issueId={issueId}
          disabled={project.status !== "ACTIVE"}
        />

        <ResolutionPanel
          organizationId={organizationId}
          projectId={projectId}
          issueId={issueId}
          currentUserId={currentUser.userId}
          canReview={project.canReview}
          canProposeLearning={project.role !== "PROJECT_VIEWER"}
          disabled={project.status !== "ACTIVE"}
        />
      </div>
    </section>
  );
}

export default async function IssueDetailPage({ params }: PageProps) {
  const { organizationId, projectId, issueId } = await params;

  if (
    !isValidUuid(organizationId) ||
    !isValidUuid(projectId) ||
    !isValidUuid(issueId)
  ) {
    notFound();
  }

  return (
    <IssueDetails
      organizationId={organizationId}
      projectId={projectId}
      issueId={issueId}
    />
  );
}
