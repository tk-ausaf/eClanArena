/** Slugs that clans cannot use, because fixed routes match first. Keep in sync with the API. */
export const RESERVED_SLUGS: readonly string[] = [
  'api', 'admin', 'login', 'signup', 'logout', 'clans', 'players', 'leaderboard', 'settings',
  'notifications', 'static', 'assets', 'media', 'help', 'about', 'terms', 'privacy', 'invite',
  'welcome', 'reset-password', 'preview',
];

export const SLUG_PATTERN = /^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$/;

export function slugify(input: string): string {
  return input
    .toLowerCase()
    .normalize('NFKD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 40)
    .replace(/-+$/g, '');
}

export function isReserved(slug: string): boolean {
  return RESERVED_SLUGS.includes(slug.toLowerCase());
}
