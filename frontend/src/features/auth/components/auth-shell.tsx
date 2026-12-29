import type { ReactNode } from "react";
import Link from "next/link";

interface AuthShellProps {
  children: ReactNode;
  footer?: ReactNode;
}

export function AuthShell({ children, footer }: AuthShellProps) {
  return (
    <main className="flex min-h-screen flex-col bg-background text-foreground">
      <header className="mx-auto flex w-full max-w-7xl items-center px-6 py-7 sm:px-10">
        <LinkBrand />
      </header>

      <div className="flex flex-1 items-center justify-center px-6 py-12">
        <div className="w-full max-w-md">
          <div className="mb-9">
            <p className="mb-3 text-xs font-semibold uppercase tracking-[0.2em] text-muted">
              Engineering knowledge workspace
            </p>
            <div className="mb-5 h-px w-12 bg-primary" />
          </div>

          {children}

          {footer ? (
            <div className="mt-8 border-t border-border pt-6 text-center text-sm text-secondary">
              {footer}
            </div>
          ) : null}
        </div>
      </div>

      <footer className="px-6 py-6 text-center text-xs text-muted">
        Built for engineering teams that learn from every resolution.
      </footer>
    </main>
  );
}

function LinkBrand() {
  return (
    <Link href="/login" className="inline-flex items-center gap-3">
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
  );
}
