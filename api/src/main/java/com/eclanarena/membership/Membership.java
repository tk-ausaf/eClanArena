package com.eclanarena.membership;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

@Document("memberships")
public class Membership {
    @Id
    public String id;
    public String clanId;
    public String userId;
    /** OWNER | ADMIN | HOST. Captain lives on the subteam. */
    public Set<String> roles = new LinkedHashSet<>();
    public String subteamId;
    public String status = "ACTIVE"; // ACTIVE | LEFT | REMOVED
    public Instant joinedAt;

    public boolean active() {
        return "ACTIVE".equals(status);
    }

    public boolean has(String role) {
        return roles.contains(role);
    }
}
