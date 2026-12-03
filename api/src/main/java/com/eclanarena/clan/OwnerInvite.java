package com.eclanarena.clan;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("ownerInvites")
public class OwnerInvite {
    @Id
    public String id;
    public String token;
    public String clanId;
    public String email;
    public Instant expiresAt;
    public Instant createdAt;
}
