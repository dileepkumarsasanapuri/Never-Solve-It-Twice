"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { refreshSession } from "../refresh-client";

export function SessionRefreshGate() {
  const router = useRouter();

  useEffect(() => {
    let active = true;

    async function refresh() {
      const ok = await refreshSession();

      if (!active) {
        return;
      }

      if (ok) {
        router.refresh();
      } else {
        router.replace("/login");
      }
    }

    void refresh();

    return () => {
      active = false;
    };
  }, [router]);

  return (
    <div className="flex min-h-screen items-center justify-center bg-background px-6 text-sm text-secondary">
      <p role="status">Refreshing your session...</p>
    </div>
  );
}
