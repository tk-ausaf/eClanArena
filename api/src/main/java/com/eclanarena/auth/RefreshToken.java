package com.eclanarena.auth;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Refresh tokens are stored as SHA-256 hashes and rotated on every use. */
@Document("refreshTokens")
public class RefreshToken {
    @Id
    public String id;
    public String userId;
    public String hash;
    public boolean remember;
    public boolean revoked;
    public Instant expiresAt;
    public Instant createdAt;
}
