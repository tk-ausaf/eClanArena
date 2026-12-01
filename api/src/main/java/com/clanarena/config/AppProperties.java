package com.clanarena.config;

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

    public record Jwt(String secret, int accessTtlMinutes, int refreshTtlDays) {}

    public record SuperAdmin(String username, String email, String password) {}

    public record Google(String clientId, String clientSecret) {
        public boolean enabled() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }
    }

    public record Storage(String endpoint, String accessKey, String secretKey, String bucket, String publicPrefix) {}

    /** Public URL without trailing slash, e.g. https://example.com */
    public String baseUrl() {
        return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Host part used in copy-ready text, e.g. example.com */
    public String displayHost() {
        return baseUrl().replaceFirst("^https?://", "");
    }
}
