package com.eclanarena.clan;

import com.eclanarena.user.Elo;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("clans")
public class Clan {
    @Id
    public String id;
    public String slug;
    public String name;
    public String logoUrl;
    public String bio;
    public Theme theme;
    public String timezone = "UTC";
    public String ownerId; // null while an owner invite is pending
    public String status = "ACTIVE"; // ACTIVE | SUSPENDED
    public String joinPolicy = "OPEN"; // OPEN | INVITE_ONLY
    public int memberCount;
    public Elo elo = new Elo();
    public int titles;
    public Instant createdAt;
    @Version
    public Long version;

    public static class Theme {
        public String primary;
        public String secondary;
        public String onPrimary;
        public String onSecondary;

        public Theme() {}

        public Theme(String primary, String secondary, String onPrimary, String onSecondary) {
            this.primary = primary;
            this.secondary = secondary;
            this.onPrimary = onPrimary;
            this.onSecondary = onSecondary;
        }
    }

    public boolean active() {
        return "ACTIVE".equals(status);
    }

    public long versionValue() {
        return version == null ? 0 : version;
    }
}
