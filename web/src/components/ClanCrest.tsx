import type { Theme } from '../api/types';
import { initials } from '../app/format';

/** Clan logo, or a coloured shield with the clan's initials. */
export function ClanCrest({
  name,
  logoUrl,
  theme,
  size = 40,
}: {
  name: string;
  logoUrl?: string | null;
  theme?: Pick<Theme, 'primary' | 'onPrimary' | 'secondary'> | null;
  size?: number;
}) {
  const style = { width: size, height: size };
  if (logoUrl) {
    return <img src={logoUrl} alt={`${name} logo`} style={style} className="shrink-0 rounded-lg bg-white object-contain" />;
  }
  const bg = theme?.primary ?? '#6B7280';
  const fg = theme?.onPrimary ?? '#FFFFFF';
  const ring = theme?.secondary ?? 'transparent';
  return (
    <span
      style={{ ...style, background: bg, color: fg, boxShadow: `inset 0 -3px 0 ${ring}`, fontSize: Math.round(size * 0.36) }}
      className="inline-flex shrink-0 items-center justify-center rounded-lg font-bold"
      aria-label={`${name} crest`}
    >
      {initials(name)}
    </span>
  );
}
