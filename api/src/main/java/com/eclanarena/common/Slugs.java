package com.eclanarena.common;

import org.springframework.http.HttpStatus;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class Slugs {
    private Slugs() {}

    public static final Pattern PATTERN = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?$");
    public static final Pattern USERNAME = Pattern.compile("^[a-zA-Z0-9_]{3,24}$");

    /** Top-level paths owned by the app; a clan slug can never take one of these. */
    public static final Set<String> RESERVED = Set.of(
            "api", "admin", "login", "signup", "logout", "clans", "players", "leaderboard", "settings",
            "notifications", "static", "assets", "media", "help", "about", "terms", "privacy", "invite",
            "welcome", "reset-password", "preview", "actuator", "oauth2", "auth", "me", "new", "manage", "search");

    public static String slugify(String input) {
        if (input == null) return "";
        String s = Normalizer.normalize(input, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (s.length() > 40) s = s.substring(0, 40).replaceAll("-+$", "");
        return s;
    }

    public static boolean isReserved(String slug) {
        return RESERVED.contains(slug);
    }

    /** Validates a clan slug: pattern and reserved list. */
    public static void requireValidClanSlug(String slug) {
        if (slug == null || !PATTERN.matcher(slug).matches()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "Slugs use lowercase letters, numbers and dashes (2-40 characters).");
        }
        if (isReserved(slug)) {
            throw ApiException.conflict("SLUG_RESERVED", "That address is reserved. Pick another.");
        }
    }

    public static void requireValidSlug(String slug) {
        if (slug == null || !PATTERN.matcher(slug).matches()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "Slugs use lowercase letters, numbers and dashes (2-40 characters).");
        }
    }
}
