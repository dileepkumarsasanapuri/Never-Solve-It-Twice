export const DEFAULT_PAGE = 0;
export const DEFAULT_PAGE_SIZE = 10;
export const MAX_PAGE_SIZE = 50;

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
  empty: boolean;
  numberOfElements: number;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function parseNonNegativeInt(
  value: string | null | undefined,
  fallback: number,
): number | null {
  if (value === null || value === undefined || value === "") {
    return fallback;
  }

  if (!/^\d+$/.test(value)) {
    return null;
  }

  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : null;
}

export function isPageResponse<T>(
  value: unknown,
  itemGuard: (item: unknown) => item is T,
): value is PageResponse<T> {
  return (
    isRecord(value) &&
    Array.isArray(value.content) &&
    value.content.every(itemGuard) &&
    typeof value.totalElements === "number" &&
    typeof value.totalPages === "number" &&
    typeof value.number === "number" &&
    typeof value.size === "number" &&
    typeof value.first === "boolean" &&
    typeof value.last === "boolean" &&
    typeof value.empty === "boolean" &&
    typeof value.numberOfElements === "number"
  );
}
