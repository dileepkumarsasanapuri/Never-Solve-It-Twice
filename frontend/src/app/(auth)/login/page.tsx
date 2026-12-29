import type { Metadata } from "next";
import Link from "next/link";
import { AuthShell } from "@/features/auth/components/auth-shell";
import { LoginForm } from "@/features/auth/components/login-form";

export const metadata: Metadata = {
  title: "Sign in | Never Solve It Twice",
  description: "Sign in to your engineering knowledge workspace.",
};

export default function LoginPage() {
  return (
    <AuthShell
      footer={
        <>
          By continuing, you agree to use this workspace responsibly.
          {" "}
          <Link href="/register" className="font-medium text-primary hover:underline">
            Create an account
          </Link>
        </>
      }
    >
      <LoginForm />
    </AuthShell>
  );
}
