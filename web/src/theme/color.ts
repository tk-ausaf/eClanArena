import type { Theme } from '../api/types';

export interface RGB {
  r: number;
  g: number;
  b: number;
}

const HEX_RE = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i;

export function isHex(value: string): boolean {
  return HEX_RE.test(value.trim());
}

export function parseHex(value: string): RGB | null {
  const m = HEX_RE.exec(value.trim());
  if (!m) return null;
  let h = m[1];
  if (h.length === 3) h = h.split('').map((c) => c + c).join('');
  const n = parseInt(h, 16);
  return { r: (n >> 16) & 255, g: (n >> 8) & 255, b: n & 255 };
}

export function toHex({ r, g, b }: RGB): string {
  const c = (v: number) => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0');
  return `#${c(r)}${c(g)}${c(b)}`.toUpperCase();
}

/** WCAG 2.x relative luminance, 0 (black) to 1 (white). */
export function luminance(hex: string): number {
  const rgb = parseHex(hex);
  if (!rgb) return 0;
  const lin = (v: number) => {
    const s = v / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * lin(rgb.r) + 0.7152 * lin(rgb.g) + 0.0722 * lin(rgb.b);
}

/** WCAG contrast ratio between two colours, 1 to 21. */
export function contrastRatio(a: string, b: string): number {
  const la = luminance(a);
  const lb = luminance(b);
  const [hi, lo] = la > lb ? [la, lb] : [lb, la];
  return (hi + 0.05) / (lo + 0.05);
}

export const LIGHT_TEXT = '#FFFFFF';
export const DARK_TEXT = '#1A1A1A';

/** Picks white or near-black text, whichever reads better on the background. */
export function readableOn(bg: string): string {
  return contrastRatio(bg, LIGHT_TEXT) >= contrastRatio(bg, DARK_TEXT) ? LIGHT_TEXT : DARK_TEXT;
}

/** Linear mix: weight 0 returns `a`, weight 1 returns `b`. */
export function mix(a: string, b: string, weight: number): string {
  const ca = parseHex(a);
  const cb = parseHex(b);
  if (!ca || !cb) return a;
  const w = Math.max(0, Math.min(1, weight));
  return toHex({ r: ca.r + (cb.r - ca.r) * w, g: ca.g + (cb.g - ca.g) * w, b: ca.b + (cb.b - ca.b) * w });
}

export interface Tints {
  50: string;
  100: string;
  200: string;
  700: string;
}

export function tints(primary: string): Tints {
  return {
    50: mix(primary, '#FFFFFF', 0.94),
    100: mix(primary, '#FFFFFF', 0.86),
    200: mix(primary, '#FFFFFF', 0.7),
    700: mix(primary, '#000000', 0.25),
  };
}

/** Threshold from the design doc: under 1.5 the two clan colours are too similar. */
export const SIMILAR_THRESHOLD = 1.5;

export function tooSimilar(a: string, b: string): boolean {
  return contrastRatio(a, b) < SIMILAR_THRESHOLD;
}

/** Fills onPrimary/onSecondary from primary/secondary. */
export function buildTheme(primary: string, secondary: string): Theme {
  return {
    primary: primary.toUpperCase(),
    secondary: secondary.toUpperCase(),
    onPrimary: readableOn(primary),
    onSecondary: readableOn(secondary),
    contrastWarning: tooSimilar(primary, secondary),
  };
}

/** CSS custom properties consumed by Tailwind's `clan-*` colours. */
export function themeVars(theme: Theme): Record<string, string> {
  const t = tints(theme.primary);
  return {
    '--clan-primary': theme.primary,
    '--clan-secondary': theme.secondary,
    '--clan-on-primary': theme.onPrimary || readableOn(theme.primary),
    '--clan-on-secondary': theme.onSecondary || readableOn(theme.secondary),
    '--clan-tint-50': t[50],
    '--clan-tint-100': t[100],
    '--clan-tint-200': t[200],
    '--clan-shade-700': t[700],
  };
}
