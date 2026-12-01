package com.clanarena.results;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("matches")
public class Match {
    @Id
    public String id;
    public String tournamentId;
    public String stage; // LEAGUE | GROUP | KNOCKOUT
    public int round;
    public String groupId;
    /** Knockout tie identifier, e.g. "R2-1" (round 2, position 1). Both legs share it. */
    public String bracketSlot;
    public int leg = 1;
    public String homeEntryId;
    public String awayEntryId;
    public Instant deadline;
    public String status = "SCHEDULED"; // SCHEDULED | COMPLETED | WALKOVER | BYE | VOID
    public Lineups lineups = new Lineups();
    public List<Game> games = new ArrayList<>();
    public Result result;
    /** Bracket slot the winner of this tie moves to, and which side there. */
    public String nextSlot;
    public String nextSide; // HOME | AWAY
    public String recordedBy;
    public Instant recordedAt;
    /** Time used to order games for Elo; fixed at first recording so edits replay in place. */
    public Instant playedAt;
    public String approval; // PENDING | DISPUTED | APPROVED
    public Dispute dispute;
    public boolean lineupReminderSent;
    public String approvedBy;
    public Instant approvedAt;
    @Version
    public Long version;

    public static class Lineups {
        public Lineup home;
        public Lineup away;
    }

    public static class Lineup {
        public List<String> starters = new ArrayList<>();
        public List<String> subs = new ArrayList<>();
        public Instant submittedAt;
        public String submittedBy;
    }

    public static class Game {
        public int order;
        public String homePlayerId;
        public String awayPlayerId;
        public int homeGoals;
        public int awayGoals;
        public boolean decider;

        public Game() {}

        public Game(int order, String homePlayerId, String awayPlayerId, int homeGoals, int awayGoals, boolean decider) {
            this.order = order;
            this.homePlayerId = homePlayerId;
            this.awayPlayerId = awayPlayerId;
            this.homeGoals = homeGoals;
            this.awayGoals = awayGoals;
            this.decider = decider;
        }
    }

    public static class Result {
        public int homeScore;
        public int awayScore;
        public int homeGoals;
        public int awayGoals;
        public String winner; // HOME | AWAY | DRAW
        public String winnerEntryId;
        public String decidedBy; // GAMES_WON | GOAL_AGGREGATE | DECIDER_GAME | HOST_DECIDES | WALKOVER | BYE
        public String tieBreakNote;
    }

    public static class Dispute {
        public String by;
        public String reason;
        public Instant at;
    }

    public boolean hasResult() {
        return "COMPLETED".equals(status) || "WALKOVER".equals(status) || "BYE".equals(status);
    }

    public boolean playedOnPitch() {
        return "COMPLETED".equals(status);
    }

    public long versionValue() {
        return version == null ? 0 : version;
    }

    public String sideOf(String entryId) {
        if (entryId == null) return null;
        if (entryId.equals(homeEntryId)) return "HOME";
        if (entryId.equals(awayEntryId)) return "AWAY";
        return null;
    }
}
