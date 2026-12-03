package com.eclanarena.tournament;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("entries")
public class Entry {
    @Id
    public String id;
    public String tournamentId;
    public String type; // PLAYER | CLAN | SUBTEAM
    public String refId; // user, clan or subteam id
    public String clanId; // owning clan for CLAN/SUBTEAM entries
    public String displayName;
    public List<String> roster = new ArrayList<>();
    public boolean rosterLocked;
    public Integer seed;
    public String groupId;
    public String status = "PENDING"; // PENDING | ACCEPTED | REJECTED | WITHDRAWN | ELIMINATED
    public String createdBy;
    public Instant createdAt;

    public boolean accepted() {
        return "ACCEPTED".equals(status) || "ELIMINATED".equals(status);
    }
}
