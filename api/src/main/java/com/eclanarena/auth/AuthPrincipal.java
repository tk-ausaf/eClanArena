package com.eclanarena.auth;

/** Authenticated caller, built from the access token. */
public record AuthPrincipal(String userId, String role) {
    public boolean superAdmin() {
        return "SUPER_ADMIN".equals(role);
    }
}
