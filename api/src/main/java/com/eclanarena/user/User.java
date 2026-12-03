package com.eclanarena.user;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("users")
public class User {
    @Id
    public String id;
    public String username;
    /** lowercase copy for case-insensitive uniqueness and login */
    public String usernameLower;
    public String displayName;
    public String email;
    public String emailLower;
    public boolean emailVerified;
    public String avatarUrl;
    public List<AuthProvider> authProviders = new ArrayList<>();
    public String passwordHash;
    public String efootballId;
    public String platform; // MOBILE | PLAYSTATION | XBOX | PC
    public String timezone = "UTC";
    public String globalRole = "PLAYER"; // PLAYER | SUPER_ADMIN
    /** Set only by SuperAdminBootstrap when it creates the account; the role is never granted to any other account. */
    public boolean superAdminAccount;
    public Elo elo = new Elo();
    public String status = "ACTIVE"; // ACTIVE | DELETED
    public boolean profileCompleted;
    public NotificationPrefs notificationPrefs = new NotificationPrefs();
    public String primaryClanId;
    public Instant createdAt;

    public static class AuthProvider {
        public String type; // GOOGLE
        public String subject;

        public AuthProvider() {}

        public AuthProvider(String type, String subject) {
            this.type = type;
            this.subject = subject;
        }
    }

    public static class NotificationPrefs {
        public boolean joinRequestDecisions = true;
        public boolean tournamentInvites = true;
        public boolean resultsRecorded = false;
    }

    public boolean isSuperAdmin() {
        return "SUPER_ADMIN".equals(globalRole);
    }

    public boolean googleLinked() {
        return authProviders.stream().anyMatch(p -> "GOOGLE".equals(p.type));
    }
}
