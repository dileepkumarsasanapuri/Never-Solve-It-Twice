import Link from "next/link";
import { io } from "next/cache";
import { notFound, redirect } from "next/navigation";
import { AddOrganizationMemberForm } from "@/features/organizations/components/add-organization-member-form";
import { CreateProjectForm } from "@/features/projects/components/create-project-form";
import { BackendApiError, backendRequest } from "@/lib/server/api-client";
import { getAuthCookies } from "@/lib/server/auth-cookies";

export const instant = false;

export const metadata = {
  title: "Organization | Never Solve It Twice",
};

type OrganizationRole = "ORG_OWNER" | "ORG_ADMIN" | "ORG_MEMBER";

interface OrganizationSummary {
  id: string;
  name: string;
  slug: string;
  role: OrganizationRole;
}

interface OrganizationMember {
  organizationId: string;
  userId: string;
  email: string;
  role: OrganizationRole;
  createdAt: string;
}

type ProjectRole =
  | "PROJECT_MAINTAINER"
  | "PROJECT_CONTRIBUTOR"
  | "PROJECT_VIEWER";

type ProjectStatus = "ACTIVE" | "ARCHIVED";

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

interface PageProps {
  params: Promise<{
    organizationId: string;
  }>;
}

function roleLabel(role: OrganizationRole): string {
  return role.replace("ORG_", "").toLowerCase();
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

async function OrganizationDetails({
  organizationId,
}: {
  organizationId: string;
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

  let members: OrganizationMember[];

  try {
    members = await backendRequest<OrganizationMember[]>(
      `/api/v1/organizations/${organizationId}/members`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    return (
      <section aria-labelledby="organization-heading">
        <Link
          href="/organizations"
          className="text-sm font-medium text-primary hover:underline"
        >
          â† All organizations
        </Link>

        <h1
          id="organization-heading"
          className="mt-6 text-3xl font-semibold tracking-tight"
        >
          {organization.name}
        </h1>

        <p className="mt-2 font-mono text-xs text-muted">
          {organization.slug}
        </p>

        <div className="mt-8">
          <ErrorMessage
            message={
              error instanceof BackendApiError
                ? error.message
                : "Unable to load organization members."
            }
          />
        </div>
      </section>
    );
  }

  let projects: ProjectSummary[] = [];
  let projectsError: string | null = null;

  try {
    projects = await backendRequest<ProjectSummary[]>(
      `/api/v1/organizations/${organizationId}/projects`,
      { accessToken },
    );
  } catch (error) {
    if (error instanceof BackendApiError && error.status === 401) {
      redirect("/login");
    }

    projectsError =
      error instanceof BackendApiError
        ? error.message
        : "Unable to load your projects.";
  }

  const canManageMembers =
    organization.role === "ORG_OWNER" ||
    organization.role === "ORG_ADMIN";

  return (
    <section aria-labelledby="organization-heading">
      <Link
        href="/organizations"
        className="text-sm font-medium text-primary hover:underline"
      >
        â† All organizations
      </Link>

      <div className="mt-7 max-w-3xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
          Organization
        </p>

        <h1
          id="organization-heading"
          className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl"
        >
          {organization.name}
        </h1>

        <div className="mt-3 flex flex-wrap items-center gap-3">
          <span className="font-mono text-xs text-muted">
            {organization.slug}
          </span>
          <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
            Your role: {roleLabel(organization.role)}
          </span>
        </div>
      </div>

      <div className="mt-12 max-w-3xl border-t border-border pt-8">
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h2 className="text-lg font-semibold tracking-tight">
            Projects
          </h2>
          <p className="text-sm text-muted">
            {projects.length} {projects.length === 1 ? "project" : "projects"}
          </p>
        </div>

        <p className="mt-2 text-sm leading-6 text-secondary">
          Active projects where you have an assigned project membership.
        </p>

        {projectsError ? (
          <div className="mt-5">
            <ErrorMessage message={projectsError} />
          </div>
        ) : projects.length === 0 ? (
          <p className="mt-5 text-sm text-secondary">
            You do not have any active project memberships in this organization yet.
          </p>
        ) : (
          <ul className="mt-5 divide-y divide-border border-y border-border">
            {projects.map((project) => (
              <li key={project.id} className="py-5">
                <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                  <div className="min-w-0">
                    <h3 className="text-base font-semibold">
                      <Link
                        href={`/organizations/${organizationId}/projects/${project.id}`}
                        className="transition-colors hover:text-primary hover:underline"
                      >
                        {project.name}
                      </Link>
                    </h3>
                    <p className="mt-1 font-mono text-xs text-muted">
                      {project.slug}
                    </p>
                    {project.description ? (
                      <p className="mt-3 text-sm leading-6 text-secondary">
                        {project.description}
                      </p>
                    ) : null}
                  </div>

                  <div className="flex shrink-0 flex-wrap items-center gap-2">
                    <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                      {projectRoleLabel(project.role)}
                    </span>
                    {project.canReview ? (
                      <span className="rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                        Reviewer
                      </span>
                    ) : null}
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>

      {canManageMembers ? (
        <div className="mt-12 max-w-3xl border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Create a project
          </h2>
          <p className="mt-2 mb-6 max-w-xl text-sm leading-6 text-secondary">
            Create a project within this organization. You will become its
            maintainer and receive review permission.
          </p>
          <CreateProjectForm organizationId={organizationId} />
        </div>
      ) : null}

      <div className="mt-12 max-w-3xl border-t border-border pt-8">
        <div className="flex flex-wrap items-baseline justify-between gap-3">
          <h2 className="text-lg font-semibold tracking-tight">
            Members
          </h2>
          <p className="text-sm text-muted">
            {members.length} {members.length === 1 ? "member" : "members"}
          </p>
        </div>

        {members.length === 0 ? (
          <p className="mt-5 text-sm text-secondary">
            No members found.
          </p>
        ) : (
          <ul className="mt-5 divide-y divide-border border-y border-border">
            {members.map((member) => (
              <li
                key={member.userId}
                className="flex flex-col gap-2 py-4 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="min-w-0">
                  <p className="truncate text-sm font-medium">
                    {member.email}
                  </p>
                  <p className="mt-1 font-mono text-xs text-muted">
                    {member.userId}
                  </p>
                </div>

                <span className="inline-flex w-fit rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
                  {roleLabel(member.role)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>

      {canManageMembers ? (
        <div className="mt-12 max-w-3xl border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Add a team member
          </h2>
          <p className="mt-2 mb-6 max-w-xl text-sm leading-6 text-secondary">
            Add someone who already has a Never Solve It Twice account.
            They will join this organization with the member role.
          </p>

          <AddOrganizationMemberForm organizationId={organizationId} />
        </div>
      ) : (
        <div className="mt-12 max-w-3xl border-t border-border pt-8">
          <p className="text-sm text-secondary">
            Only organization owners and administrators can add members.
          </p>
        </div>
      )}
    </section>
  );
}

export default async function OrganizationDetailPage({
  params,
}: PageProps) {
  const { organizationId } = await params;

  if (
    !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
      organizationId,
    )
  ) {
    notFound();
  }

  return <OrganizationDetails organizationId={organizationId} />;
}
