package com.clanarena.auth;

import com.clanarena.config.AppProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Issues and validates short-lived HS256 access tokens. */
@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "clanarena";

    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Duration accessTtl;

    public JwtService(AppProperties props) {
        byte[] secret;
        String configured = props.jwt().secret();
        if (configured == null || configured.isBlank()) {
            log.warn("JWT secret not configured; generating an ephemeral one. Sessions reset on restart.");
            secret = new byte[48];
            new SecureRandom().nextBytes(secret);
        } else {
            secret = configured.trim().getBytes(StandardCharsets.UTF_8);
            if (secret.length < 32) throw new IllegalStateException("JWT secret must be at least 32 bytes");
        }
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.accessTtl = Duration.ofMinutes(props.jwt().accessTtlMinutes());
    }

    public Duration accessTtl() {
        return accessTtl;
    }

    public String issue(String userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(userId)
                .issuedAt(now)
                .expiresAt(now.plus(accessTtl))
                .claim("role", role)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** Returns the principal, or empty when the token is invalid or expired. */
    public Optional<AuthPrincipal> parse(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            return Optional.of(new AuthPrincipal(jwt.getSubject(), jwt.getClaimAsString("role")));
        } catch (JwtException e) {
            return Optional.empty();
        }
    }
}
