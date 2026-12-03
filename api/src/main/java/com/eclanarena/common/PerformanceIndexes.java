package com.eclanarena.common;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.stereotype.Component;

/**
 * Indexes behind the paged and aggregated reads: player game history, clan member list, dashboard open tournaments,
 * subteam leaderboard and title counts. Kept apart from the core index set; a failure here is logged, not fatal.
 */
@Component
@Order(100)
public class PerformanceIndexes implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(PerformanceIndexes.class);

    private final MongoTemplate mongo;

    public PerformanceIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        // game history: newest completed games for a player
        ensure("matches", idx(new Document("games.homePlayerId", 1).append("status", 1).append("playedAt", -1), "g_home_status_played"));
        ensure("matches", idx(new Document("games.awayPlayerId", 1).append("status", 1).append("playedAt", -1), "g_away_status_played"));
        // dashboard due matches and subteam table: matches by entry
        ensure("matches", idx(new Document("homeEntryId", 1).append("status", 1), "home_entry_status"));
        ensure("matches", idx(new Document("awayEntryId", 1).append("status", 1), "away_entry_status"));
        // member list: active members of a clan, optionally by subteam
        ensure("memberships", idx(new Document("clanId", 1).append("status", 1).append("subteamId", 1), "clan_status_subteam"));
        // subteam leaderboard and player titles: entries by what they represent
        ensure("entries", idx(new Document("type", 1).append("refId", 1).append("status", 1), "type_ref_status"));
        // dashboard: tournaments open for registration, soonest closing first
        ensure("tournaments", idx(new Document("status", 1).append("registrationClosesAt", 1), "status_reg_closes"));
        // titles: completed tournaments by winner / runner-up entry
        ensure("tournaments", idx(new Document("winnerEntryId", 1), "winner_entry"));
        ensure("tournaments", idx(new Document("runnerUpEntryId", 1), "runner_up_entry"));
        // kick-off reminders: scheduled matches not yet reminded
        ensure("matches", idx(new Document("scheduledAt", 1).append("kickoffReminderSent", 1), "scheduled_reminder"));
        // super admin approval queue (oldest first) and Elo replays (approved results by time)
        ensure("matches", idx(new Document("approval", 1).append("playedAt", 1), "approval_played"));
        ensure("matches", idx(new Document("status", 1).append("approval", 1).append("playedAt", 1), "status_approval_played"));
    }

    private static IndexDefinition idx(Document keys, String name) {
        return new CompoundIndexDefinition(keys).named(name);
    }

    private void ensure(String collection, IndexDefinition def) {
        try {
            mongo.indexOps(collection).ensureIndex(def);
        } catch (RuntimeException e) {
            log.warn("Could not create index on {}: {}", collection, e.getMessage());
        }
    }
}
