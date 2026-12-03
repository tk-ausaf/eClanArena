package com.eclanarena.auth;

import com.eclanarena.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Static access to the caller; services use it instead of passing principals around. */
public final class CurrentUser {
    private CurrentUser() {}

    public static Optional<AuthPrincipal> principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthPrincipal p) return Optional.of(p);
        return Optional.empty();
    }

    public static Optional<String> id() {
        return principal().map(AuthPrincipal::userId);
    }

    /** Caller id or null when anonymous. */
    public static String idOrNull() {
        return id().orElse(null);
    }

    public static String requireId() {
        return id().orElseThrow(ApiException::unauthenticated);
    }

    public static boolean superAdmin() {
        return principal().map(AuthPrincipal::superAdmin).orElse(false);
    }

    public static void requireSuperAdmin() {
        if (!superAdmin()) throw ApiException.forbidden();
    }
}
