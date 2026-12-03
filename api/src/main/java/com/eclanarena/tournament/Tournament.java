package com.eclanarena.tournament;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("tournaments")
public class Tournament {
    @Id
    public String id;
    public String hostClanId;
    public String slug;
    public String name;
    public String description;
    public String participantType; // PLAYER | CLAN | SUBTEAM
    public String structure; // KNOCKOUT | LEAGUE | GROUPS_THEN_KNOCKOUT
    public String entryPolicy; // CLAN_ONLY | OPEN | INVITE_ONLY
    public List<Invite> invited = new ArrayList<>();
    public int maxEntries;
    public MatchFormat matchFormat = new MatchFormat();
    public Points points = new Points();
    public Groups groups;
    public boolean doubleRoundRobin;
    public Score walkoverScore = new Score(3, 0);
    public boolean rated;
    public List<String> hostIds = new ArrayList<>();
    public String status = "DRAFT"; // DRAFT | REGISTRATION | LOCKED | ONGOING | COMPLETED | CANCELLED
    public Instant registrationClosesAt;
    public Instant startsAt;
    public int roundIntervalDays = 7;
    public Integer totalRounds;
    /** Rounds in the league or group stage (0 for pure knockout). */
    public int groupRounds;
    /** Rounds in the knockout stage (0 for league). Known at lock time, also for groups-then-knockout. */
    public int knockoutRounds;
    /** true once the knockout stage of GROUPS_THEN_KNOCKOUT has been generated */
    public boolean knockoutGenerated;
    public String winnerEntryId;
    public String runnerUpEntryId;
    public Instant completedAt;
    public String createdBy;
    public Instant createdAt;
    @Version
    public Long version;

    public static class Invite {
        public String type;
        public String refId;

        public Invite() {}

        public Invite(String type, String refId) {
            this.type = type;
            this.refId = refId;
        }
    }

    public static class MatchFormat {
        public int starters = 3;
        public int subs = 2;
        public int games = 3;
        public String decideBy = "GAMES_WON"; // GAMES_WON | GOAL_AGGREGATE
        public String tieBreak = "GOAL_AGGREGATE"; // GOAL_AGGREGATE | DECIDER_GAME | HOST_DECIDES
        public int legs = 1;
    }

    public static class Points {
        public int win = 3;
        public int draw = 1;
        public int loss = 0;
    }

    public static class Groups {
        public int count;
        public int advancePerGroup;
    }

    public static class Score {
        public int home;
        public int away;

        public Score() {}

        public Score(int home, int away) {
            this.home = home;
            this.away = away;
        }
    }

    public long versionValue() {
        return version == null ? 0 : version;
    }

    public boolean isPlayer() {
        return "PLAYER".equals(participantType);
    }

    public boolean hasKnockout() {
        return !"LEAGUE".equals(structure);
    }
}
