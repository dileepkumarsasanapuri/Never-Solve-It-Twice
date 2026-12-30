export function isValidIfMatchVersion(value: string | null): value is string {
  return value !== null && /^(?:"\d+"|\d+)$/.test(value);
}
