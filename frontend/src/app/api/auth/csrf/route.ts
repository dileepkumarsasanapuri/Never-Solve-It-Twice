import { NextResponse } from "next/server";
import { getOrCreateCsrfToken } from "@/lib/server/csrf";

export async function GET() {
  const csrfToken = await getOrCreateCsrfToken();

  return NextResponse.json(
    { csrfToken },
    {
      headers: {
        "Cache-Control": "no-store",
        "Pragma": "no-cache",
      },
    },
  );
}
