import { Suspense } from "react";
import { redirect } from "next/navigation";
import { requireAuthenticatedUser } from "@/lib/server/session";

export const instant = false;

async function AuthenticatedRedirect() {
  await requireAuthenticatedUser();
  redirect("/dashboard");
  return null;
}

export default function HomePage() {
  return (
    <Suspense fallback={null}>
      <AuthenticatedRedirect />
    </Suspense>
  );
}
