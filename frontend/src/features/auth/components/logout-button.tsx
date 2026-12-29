"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { AuthError, logout } from "../auth-client";

export function LogoutButton() {
  const router = useRouter();
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState("");

  async function handleLogout() {
    setError("");
    setIsSubmitting(true);

    try {
      await logout();
      router.replace("/login");
      router.refresh();
    } catch (cause) {
      if (cause instanceof AuthError) {
        console.error("[LogoutButton] Logout failed:", cause);
        if (cause.code === "INVALID_ORIGIN") {
          setError("Logout was rejected. Please reload and try again.");
          setIsSubmitting(false);
          return;
        }

        // The BFF clears browser cookies even when backend revocation fails.
        router.replace("/login?logout=unconfirmed");
        router.refresh();
        return;
      }

      setError("Unable to complete logout. Please try again.");
      setIsSubmitting(false);
    }
  }

  return (
    <div className="flex flex-col items-end gap-1">
      <button
        type="button"
        onClick={handleLogout}
        disabled={isSubmitting}
        className="rounded-lg border border-border px-3 py-2 text-sm font-medium text-secondary transition hover:bg-background hover:text-foreground focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus disabled:cursor-not-allowed disabled:opacity-60"
      >
        {isSubmitting ? "Signing out..." : "Sign out"}
      </button>

      {error ? (
        <p role="alert" className="text-xs text-error">
          {error}
        </p>
      ) : null}
    </div>
  );
}
