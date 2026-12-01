const browserTz = (): string => Intl.DateTimeFormat().resolvedOptions().timeZone;

export function formatDate(iso: string | null | undefined, tz?: string): string {
  if (!iso) return '-';
  return new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric', timeZone: tz ?? browserTz() }).format(new Date(iso));
}

export function formatShortDate(iso: string | null | undefined, tz?: string): string {
  if (!iso) return '-';
  return new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', timeZone: tz ?? browserTz() }).format(new Date(iso));
}

export function formatDateTime(iso: string | null | undefined, tz?: string): string {
  if (!iso) return '-';
  return new Intl.DateTimeFormat(undefined, {
    weekday: 'short', day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: tz ?? browserTz(),
  }).format(new Date(iso));
}

export function relativeTime(iso: string): string {
  const diff = (Date.now() - new Date(iso).getTime()) / 1000;
  if (diff < 60) return 'just now';
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  if (diff < 86400) return `${Math.floor(diff / 3600)} h ago`;
  if (diff < 7 * 86400) return `${Math.floor(diff / 86400)} d ago`;
  return formatShortDate(iso);
}

/** "2026-11-22T13:30" for <input type="datetime-local"> from an ISO string */
export function toLocalInput(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(value: string): string | null {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[1][0]).toUpperCase();
}

export const PLATFORM_LABEL: Record<string, string> = {
  MOBILE: 'Mobile',
  PLAYSTATION: 'PlayStation',
  XBOX: 'Xbox',
  PC: 'PC',
};

export const TIMEZONES: string[] = (() => {
  const intl = Intl as unknown as { supportedValuesOf?: (k: string) => string[] };
  try {
    if (intl.supportedValuesOf) return intl.supportedValuesOf('timeZone');
  } catch {
    /* ignore */
  }
  return ['UTC', 'Asia/Kolkata', 'Asia/Dubai', 'Europe/London', 'America/New_York'];
})();

export function rounded(n: number): number {
  return Math.round(n);
}

export function signed(n: number, digits = 1): string {
  const s = n.toFixed(digits);
  return n > 0 ? `+${s}` : s;
}
