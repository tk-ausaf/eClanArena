package com.eclanarena.config;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.TransactionDefinition;

import java.time.Duration;

@Configuration
@EnableMongoRepositories(basePackages = "com.eclanarena", considerNestedRepositories = true)
public class MongoConfig {
    private static final Logger log = LoggerFactory.getLogger(MongoConfig.class);

    private final MongoTemplate mongo;

    public MongoConfig(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /**
     * Multi-document writes (result recording, fixture generation) run in transactions on the replica set.
     * Set MONGO_TRANSACTIONS=false to run against a standalone mongod in local experiments.
     */
    @Bean
    PlatformTransactionManager transactionManager(MongoDatabaseFactory factory, AppProperties props) {
        if (props.mongoTransactions()) {
            return new MongoTransactionManager(factory);
        }
        return new AbstractPlatformTransactionManager() {
            @Override protected Object doGetTransaction() { return new Object(); }
            @Override protected void doBegin(Object tx, TransactionDefinition def) {}
            @Override protected void doCommit(DefaultTransactionStatus status) {}
            @Override protected void doRollback(DefaultTransactionStatus status) {}
        };
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(0)
    public void ensureIndexes() {
        ops("users").ensureIndex(new Index("usernameLower", Sort.Direction.ASC).unique().named("uniq_username"));
        ops("users").ensureIndex(new Index("emailLower", Sort.Direction.ASC).unique()
                .partial(PartialIndexFilter.of(Criteria.where("emailLower").type(2))).named("uniq_email"));
        ops("users").ensureIndex(compound(new Document("authProviders.type", 1).append("authProviders.subject", 1))
                .unique().partial(PartialIndexFilter.of(Criteria.where("authProviders.subject").exists(true)))
                .named("uniq_provider_subject"));
        ops("users").ensureIndex(new Index("elo.rating", Sort.Direction.DESC).named("elo_desc"));

        ops("clans").ensureIndex(new Index("slug", Sort.Direction.ASC).unique().named("uniq_slug"));
        ops("clans").ensureIndex(new Index("elo.rating", Sort.Direction.DESC).named("elo_desc"));

        ops("memberships").ensureIndex(compound(new Document("clanId", 1).append("userId", 1)).unique().named("uniq_clan_user"));
        ops("memberships").ensureIndex(new Index("userId", Sort.Direction.ASC).named("user"));

        ops("subteams").ensureIndex(compound(new Document("clanId", 1).append("slug", 1)).unique().named("uniq_clan_slug"));

        ops("joinRequests").ensureIndex(compound(new Document("clanId", 1).append("userId", 1)).unique()
                .partial(PartialIndexFilter.of(Criteria.where("status").is("PENDING"))).named("uniq_pending"));

        ops("ownerInvites").ensureIndex(new Index("token", Sort.Direction.ASC).unique().named("uniq_token"));
        ops("ownerInvites").ensureIndex(new Index("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO).named("ttl"));

        ops("tournaments").ensureIndex(compound(new Document("hostClanId", 1).append("slug", 1)).unique().named("uniq_clan_slug"));
        ops("tournaments").ensureIndex(compound(new Document("status", 1).append("startsAt", 1)).named("status_starts"));

        ops("entries").ensureIndex(compound(new Document("tournamentId", 1).append("status", 1)).named("t_status"));
        ops("entries").ensureIndex(compound(new Document("tournamentId", 1).append("type", 1).append("refId", 1))
                .unique().named("uniq_t_ref"));
        ops("entries").ensureIndex(new Index("roster", Sort.Direction.ASC).named("roster"));

        ops("matches").ensureIndex(compound(new Document("tournamentId", 1).append("round", 1)).named("t_round"));
        ops("matches").ensureIndex(compound(new Document("tournamentId", 1).append("status", 1)).named("t_status"));
        ops("matches").ensureIndex(compound(new Document("status", 1).append("playedAt", 1)).named("status_played"));
        ops("matches").ensureIndex(new Index("games.homePlayerId", Sort.Direction.ASC).named("g_home"));
        ops("matches").ensureIndex(new Index("games.awayPlayerId", Sort.Direction.ASC).named("g_away"));

        ops("standings").ensureIndex(compound(new Document("tournamentId", 1).append("groupId", 1)).unique().named("uniq_t_group"));

        ops("ratingEvents").ensureIndex(compound(new Document("subjectType", 1).append("subjectId", 1).append("occurredAt", 1))
                .named("subject_time"));
        ops("ratingEvents").ensureIndex(new Index("matchId", Sort.Direction.ASC).named("match"));
        ops("ratingEvents").ensureIndex(new Index("occurredAt", Sort.Direction.ASC).named("time"));

        ops("notifications").ensureIndex(compound(new Document("userId", 1).append("read", 1).append("createdAt", -1))
                .named("feed"));
        // Notifications are deleted 90 days after they were created (read or not), so the feed never grows unbounded.
        ops("notifications").ensureIndex(new Index("createdAt", Sort.Direction.ASC).expire(Duration.ofDays(90))
                .named("ttl"));

        ops("auditLogs").ensureIndex(compound(new Document("targetType", 1).append("targetId", 1).append("at", -1))
                .named("target"));
        ops("auditLogs").ensureIndex(new Index("at", Sort.Direction.DESC).named("at"));

        ops("refreshTokens").ensureIndex(new Index("hash", Sort.Direction.ASC).unique().named("uniq_hash"));
        ops("refreshTokens").ensureIndex(new Index("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO).named("ttl"));
        ops("emailTokens").ensureIndex(new Index("hash", Sort.Direction.ASC).unique().named("uniq_hash"));
        ops("emailTokens").ensureIndex(new Index("expiresAt", Sort.Direction.ASC).expire(Duration.ZERO).named("ttl"));
        ops("idempotencyKeys").ensureIndex(new Index("createdAt", Sort.Direction.ASC).expire(Duration.ofHours(24)).named("ttl"));
        ops("emailQueue").ensureIndex(compound(new Document("status", 1).append("nextAttemptAt", 1)).named("due"));
        // Only SENT and FAILED emails carry finishedAt, so queued mail is never expired; finished ones go after 30 days.
        ops("emailQueue").ensureIndex(new Index("finishedAt", Sort.Direction.ASC).expire(Duration.ofDays(30))
                .named("ttl"));
        log.info("MongoDB indexes ensured");
    }

    private IndexOperations ops(String collection) {
        return mongo.indexOps(collection);
    }

    private static CompoundIndexDefinition compound(Document keys) {
        return new CompoundIndexDefinition(keys);
    }
}
