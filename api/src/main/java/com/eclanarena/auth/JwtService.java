package com.eclanarena.auth;

import com.eclanarena.config.AppProperties;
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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Issues and validates short-lived HS256 access tokens.
 *
 * <p>Key rotation: new tokens are signed with the current key ({@code jwt_secret}) and carry its key id. Keys listed
 * in {@code jwt_previous_secrets} are still accepted for verification. To rotate: move the current secret into
 * jwt_previous_secrets, put a new one in jwt_secret, restart; remove the old key once the access token lifetime has
 * passed. Refresh tokens are opaque database records, so rotation never logs anyone out.
 */
@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ISSUER = "eclanarena";

    private final NimbusJwtEncoder encoder;
    private final String currentKid;
    /** Key id to decoder; the current key comes first. */
    private final Map<String, NimbusJwtDecoder> decoders = new LinkedHashMap<>();
    private final Duration accessTtl;

    public JwtService(AppProperties props) {
        byte[] secret;
        String configured = props.jwt().secret();
        if (configured == null || configured.isBlank()) {
            log.warn("JWT secret not configured; generating an ephemeral one. Sessions reset on restart.");
            secret = new byte[48];
            new SecureRandom().nextBytes(secret);
        } else {
            secret = keyBytes(configured);
        }
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.currentKid = kid(secret);
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        decoders.put(currentKid, decoder(key));
        for (String old : props.jwt().previous()) {
            byte[] b = keyBytes(old);
            decoders.putIfAbsent(kid(b), decoder(new SecretKeySpec(b, "HmacSHA256")));
        }
        if (decoders.size() > 1) log.info("Accepting access tokens signed with {} previous key(s)", decoders.size() - 1);
        this.accessTtl = Duration.ofMinutes(props.jwt().accessTtlMinutes());
    }

    private static byte[] keyBytes(String s) {
        byte[] b = s.trim().getBytes(StandardCharsets.UTF_8);
        if (b.length < 32) throw new IllegalStateException("JWT secrets must be at least 32 bytes");
        return b;
    }

    private static NimbusJwtDecoder decoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    /** Short, non-reversible key id: the first 8 bytes of the key's SHA-256, hex encoded. */
    private static String kid(byte[] secret) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(secret);
            return HexFormat.of().formatHex(d, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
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
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).keyId(currentKid).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** Returns the principal, or empty when the token is invalid or expired. */
    public Optional<AuthPrincipal> parse(String token) {
        NimbusJwtDecoder byKid = decoders.get(headerKid(token));
        Iterable<NimbusJwtDecoder> candidates = byKid != null ? java.util.List.of(byKid) : decoders.values();
        for (NimbusJwtDecoder d : candidates) {
            try {
                Jwt jwt = d.decode(token);
                return Optional.of(new AuthPrincipal(jwt.getSubject(), jwt.getClaimAsString("role")));
            } catch (JwtException e) {
                // try the next key
            }
        }
        return Optional.empty();
    }

    private static String headerKid(String token) {
        try {
            return com.nimbusds.jwt.SignedJWT.parse(token).getHeader().getKeyID();
        } catch (java.text.ParseException | RuntimeException e) {
            return null;
        }
    }
}
