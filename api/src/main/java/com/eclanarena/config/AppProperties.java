package com.eclanarena.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String brandName,
        String publicUrl,
        String mailFrom,
        boolean cookiesSecure,
        boolean mongoTransactions,
        Jwt jwt,
        SuperAdmin superAdmin,
        Google google,
        Storage storage,
        boolean seed) {

    /**
     * @param secret          current signing key; new tokens are signed with it
     * @param previousSecrets older keys, comma separated, still accepted for verification during a rotation
     */
    public record Jwt(String secret, String previousSecrets, int accessTtlMinutes, int refreshTtlDays) {
        public java.util.List<String> previous() {
            if (previousSecrets == null || previousSecrets.isBlank()) return java.util.List.of();
            return java.util.Arrays.stream(previousSecrets.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
    }

    public record SuperAdmin(String username, String email, String password) {}

    public boolean isSuperAdminUsername(String username) {
        String configured = superAdmin == null ? null : superAdmin.username();
        return username != null && configured != null && !configured.isBlank() && configured.equalsIgnoreCase(username.trim());
    }

    /** True when PUBLIC_URL points at a real https site rather than a local or test host. */
    public boolean looksLikeProduction() {
        String host = displayHost().toLowerCase(java.util.Locale.ROOT).replaceFirst("[:/].*$", "");
        boolean local = host.equals("localhost") || host.equals("127.0.0.1") || host.endsWith(".localhost")
                || host.endsWith(".test") || host.endsWith(".local");
        return baseUrl().startsWith("https://") && !local;
    }

    public record Google(String clientId, String clientSecret) {
        public boolean enabled() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }
    }

    /**
     * S3-compatible object storage (MinIO locally, Cloudflare R2 or similar in production).
     *
     * @param region       empty for MinIO; "auto" for Cloudflare R2
     * @param publicPrefix URL prefix stored in logoUrl/avatarUrl, e.g. https://media.example.com
     */
    public record Storage(String endpoint, String region, String accessKey, String secretKey, String bucket,
                          String publicPrefix) {
        public boolean hasRegion() {
            return region != null && !region.isBlank();
        }
    }

    /** Public URL without trailing slash, e.g. https://example.com */
    public String baseUrl() {
        return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Host part used in copy-ready text, e.g. example.com */
    public String displayHost() {
        return baseUrl().replaceFirst("^https?://", "");
    }
}
