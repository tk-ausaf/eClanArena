/** Working brand name; swap via VITE_BRAND_NAME at build time. */
export const BRAND_NAME: string = import.meta.env.VITE_BRAND_NAME ?? 'eClanArena';

/** Public host shown in clan URLs (e.g. "example.com"); defaults to the current host. */
export function siteHost(): string {
  return import.meta.env.VITE_SITE_HOST ?? window.location.host;
}

export function absoluteUrl(path: string): string {
  const p = path.startsWith('/') ? path : `/${path}`;
  return `${window.location.protocol}//${siteHost()}${p}`;
}

/** Display form without protocol, e.g. "example.com/tuskers". */
export function displayUrl(path: string): string {
  const p = path.startsWith('/') ? path : `/${path}`;
  return `${siteHost()}${p}`;
}
