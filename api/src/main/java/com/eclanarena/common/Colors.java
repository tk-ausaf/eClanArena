package com.eclanarena.common;

import java.util.Locale;
import java.util.regex.Pattern;

/** WCAG relative luminance and contrast helpers for clan themes. */
public final class Colors {
    private Colors() {}

    public static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");
    public static final String DARK_TEXT = "#1A1A1A";
    public static final String LIGHT_TEXT = "#FFFFFF";

    public static String normalize(String hex) {
        if (hex == null || !HEX.matcher(hex).matches()) {
            throw ApiException.validation("Colours must be hex values like #0F6E56.");
        }
        return hex.toUpperCase(Locale.ROOT);
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    public static double luminance(String hex) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
    }

    public static double contrast(String a, String b) {
        double la = luminance(a), lb = luminance(b);
        double hi = Math.max(la, lb), lo = Math.min(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** Picks white or near-black text, whichever reads better on the background. */
    public static String readableOn(String bg) {
        return contrast(bg, LIGHT_TEXT) >= contrast(bg, DARK_TEXT) ? LIGHT_TEXT : DARK_TEXT;
    }

    /** True when primary and secondary are too similar to tell apart (ratio under 1.5). */
    public static boolean tooSimilar(String primary, String secondary) {
        return contrast(primary, secondary) < 1.5;
    }
}
