import { describe, expect, it } from 'vitest';
import { buildTheme, contrastRatio, mix, parseHex, readableOn, tints, tooSimilar, toHex } from './color';

describe('colour helpers', () => {
  it('parses short and long hex', () => {
    expect(parseHex('#fff')).toEqual({ r: 255, g: 255, b: 255 });
    expect(parseHex('0F6E56')).toEqual({ r: 15, g: 110, b: 86 });
    expect(parseHex('nope')).toBeNull();
    expect(toHex({ r: 15, g: 110, b: 86 })).toBe('#0F6E56');
  });

  it('computes WCAG contrast', () => {
    expect(contrastRatio('#000000', '#FFFFFF')).toBeCloseTo(21, 5);
    expect(contrastRatio('#777777', '#777777')).toBeCloseTo(1, 5);
  });

  it('picks readable text', () => {
    expect(readableOn('#0F6E56')).toBe('#FFFFFF');
    expect(readableOn('#EF9F27')).toBe('#1A1A1A');
    expect(readableOn('#F4C0D1')).toBe('#1A1A1A');
  });

  it('flags similar colours under 1.5', () => {
    expect(tooSimilar('#0F6E56', '#EF9F27')).toBe(false);
    expect(tooSimilar('#993556', '#9A3A5A')).toBe(true);
    expect(buildTheme('#993556', '#F4C0D1').contrastWarning).toBe(false);
  });

  it('mixes and tints', () => {
    expect(mix('#000000', '#FFFFFF', 0.5)).toBe('#808080');
    const t = tints('#0F6E56');
    expect(contrastRatio(t[50], '#FFFFFF')).toBeLessThan(1.2);
    expect(contrastRatio(t[700], '#FFFFFF')).toBeGreaterThan(contrastRatio('#0F6E56', '#FFFFFF'));
  });
});
