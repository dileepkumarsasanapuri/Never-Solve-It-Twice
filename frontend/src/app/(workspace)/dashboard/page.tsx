export const instant = false;

export const metadata = {
  title: "Overview | Never Solve It Twice",
};

export default function DashboardPage() {
  return (
    <section aria-labelledby="dashboard-heading">
      <div className="max-w-3xl">
        <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted">
          Workspace overview
        </p>

        <h1
          id="dashboard-heading"
          className="mt-3 text-3xl font-semibold tracking-tight sm:text-4xl"
        >
          Engineering knowledge, in one place.
        </h1>

        <p className="mt-4 max-w-2xl text-sm leading-7 text-secondary">
          Capture difficult problems, investigate their causes, verify
          solutions, and make what your team learns available for the next
          time.
        </p>
      </div>

      <div className="mt-12 border-t border-border pt-8">
        <h2 className="text-lg font-semibold tracking-tight">
          Your workspace
        </h2>
        <p className="mt-2 max-w-xl text-sm leading-6 text-secondary">
          Your organization and project workspaces will appear here. Once
          you create or join a project, you can start recording issues and
          preserving verified solutions.
        </p>
      </div>
    </section>
  );
}
