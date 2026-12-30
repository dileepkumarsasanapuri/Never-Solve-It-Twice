import { Suspense, type ReactNode } from "react";
import Link from "next/link";
import { LogoutButton } from "@/features/auth/components/logout-button";
import { SessionRefreshGate } from "@/features/auth/components/session-refresh-gate";
import { getAuthCookies } from "@/lib/server/auth-cookies";
import { requireAuthenticatedUser } from "@/lib/server/session";

export const instant = false;

async function AuthenticatedWorkspaceLayout({
  children,
}: {
  children: ReactNode;
}) {
  const { accessToken, refreshToken } = await getAuthCookies();

  if (!accessToken && refreshToken) {
    return <SessionRefreshGate />;
  }

  const user = await requireAuthenticatedUser();

  return (
    <div className="min-h-screen bg-background text-foreground">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-4 px-6 py-4 sm:px-10">
          <Link href="/dashboard" className="inline-flex items-center gap-3">
            <span
              aria-hidden="true"
              className="flex size-9 items-center justify-center rounded-lg bg-primary text-sm font-semibold text-primary-foreground"
            >
              N
            </span>
            <span className="text-sm font-semibold tracking-tight">
              Never Solve It Twice
            </span>
          </Link>

          <div className="flex items-center gap-4">
            <span
              className="hidden max-w-40 truncate font-mono text-xs text-secondary sm:inline"
              title={user.userId}
            >
              {user.userId}
            </span>
            <LogoutButton />
          </div>
        </div>
      </header>

      <div className="mx-auto flex w-full max-w-7xl">
        <aside className="hidden w-60 shrink-0 border-r border-border px-5 py-8 md:block">
          <p className="mb-4 px-3 text-xs font-semibold uppercase tracking-wider text-muted">
            Workspace
          </p>
          <nav aria-label="Workspace navigation" className="space-y-1">
            <Link
              href="/dashboard"
              className="block rounded-lg px-3 py-2.5 text-sm font-medium text-secondary transition hover:bg-surface hover:text-foreground"
            >
              Overview
            </Link>
            <Link
              href="/organizations"
              className="block rounded-lg px-3 py-2.5 text-sm font-medium text-secondary transition hover:bg-surface hover:text-foreground"
            >
              Organizations
            </Link>
          </nav>
        </aside>

        <main className="min-w-0 flex-1 px-6 py-10 sm:px-10">
          {children}
        </main>
      </div>
    </div>
  );
}

export default function WorkspaceLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <Suspense
      fallback={<div className="min-h-screen bg-background text-foreground" />}
    >
      <AuthenticatedWorkspaceLayout>{children}</AuthenticatedWorkspaceLayout>
    </Suspense>
  );
}
