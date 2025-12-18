export function normalizePh(raw?: string | null): string | null {
  if (!raw) return null;
  const digits = raw.replace(/[^0-9]/g, "");
  if (digits.startsWith("09") && digits.length === 11) return "+63" + digits.slice(1);
  if (digits.startsWith("639") && digits.length === 12) return "+" + digits;
  if (digits.startsWith("+639") && digits.length === 13) return digits;
  return null;
}
