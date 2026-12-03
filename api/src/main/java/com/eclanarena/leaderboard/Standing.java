package com.eclanarena.leaderboard;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("standings")
public class Standing {
    @Id
    public String id;
    public String tournamentId;
    public String groupId;
    public Instant updatedAt;
    public List<Row> rows = new ArrayList<>();

    public static class Row {
        public String entryId;
        public int played, won, drawn, lost;
        public int gamesFor, gamesAgainst, goalsFor, goalsAgainst, points;
        public List<String> form = new ArrayList<>();

        public int gamesDiff() { return gamesFor - gamesAgainst; }
        public int goalDiff() { return goalsFor - goalsAgainst; }
    }
}
