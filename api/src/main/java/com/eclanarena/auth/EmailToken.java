package com.eclanarena.auth;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** One-time tokens for email verification and password reset, stored hashed. */
@Document("emailTokens")
public class EmailToken {
    @Id
    public String id;
    public String userId;
    public String purpose; // VERIFY | RESET
    public String hash;
    public boolean used;
    public Instant expiresAt;
}
