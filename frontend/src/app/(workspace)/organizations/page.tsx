import { io } from "next/cache";
import { redirect } from "next/navigation";
import { BackendApiError, backendRequest } from "@/lib/server/api-client";
import { getAuthCookies } from "@/lib/server/auth-cookies";
import { CreateOrganizationForm } from "@/features/organizations/components/create-organization-form";
import Link from "next/link";

export const instant = false;

export const metadata = {
  title: "Organizations | Never Solve It Twice",
};

interface OrganizationSummary {
  id: string;
  name: string;
  slug: string;
  role: "ORG_OWNER" | "ORG_ADMIN" | "ORG_MEMBER";
}

async function OrganizationList() {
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
      <div
        role="alert"
        className="rounded-lg border border-error/30 bg-error/10 px-4 py-3 text-sm text-error"
      >
        {error instanceof BackendApiError
          ? error.message
          : "Unable to load organizations. Please try again."}
      </div>
    );
  }

  if (organizations.length === 0) {
    return (
      <div className="border-t border-border pt-6">
        <p className="text-sm font-medium">No organizations yet</p>
        <p className="mt-2 max-w-xl text-sm leading-6 text-secondary">
          Create an organization to give your team a shared place to record
          engineering issues, investigate causes, and preserve verified
          solutions.
        </p>
      </div>
    );
  }

  return (
    <div className="divide-y divide-border border-y border-border">
      {organizations.map((organization) => (
        <Link
          key={organization.id}
          href={`/organizations/${organization.id}`}
          className="group flex flex-col gap-3 py-5 transition hover:bg-surface sm:flex-row sm:items-center sm:justify-between sm:px-4"
        >
          <div className="min-w-0">
            <h3 className="truncate text-base font-semibold tracking-tight group-hover:text-primary">
              {organization.name}
            </h3>
            <p className="mt-1 font-mono text-xs text-muted">
              {organization.slug}
            </p>
          </div>

          <span className="inline-flex w-fit rounded-full border border-border px-3 py-1 text-xs font-medium text-secondary">
            {organization.role.replace("ORG_", "").toLowerCase()}
          </span>
        </Link>
      ))}
    </div>
  );
}

export default function OrganizationsPage() {
  return (
    <section aria-labelledby="organizations-heading">
      <div className="max-w-3xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
          Workspace
        </p>

        <h1
          id="organizations-heading"
          className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl"
        >
          Organizations
        </h1>

        <p className="mt-4 text-sm leading-7 text-secondary">
          Manage the teams and engineering workspaces you belong to.
        </p>
      </div>

      <div className="mt-10 max-w-3xl">
        <div className="flex items-center justify-between gap-4">
          <h2 className="text-lg font-semibold tracking-tight">
            Your organizations
          </h2>
        </div>

        <div className="mt-5">
          <OrganizationList />
        </div>

        <div className="mt-12 border-t border-border pt-8">
          <h2 className="text-lg font-semibold tracking-tight">
            Create an organization
          </h2>
          <p className="mt-2 mb-6 text-sm leading-6 text-secondary">
            Start a shared workspace for your engineering team.
          </p>

          <CreateOrganizationForm />
        </div>
      </div>
    </section>
  );
}
