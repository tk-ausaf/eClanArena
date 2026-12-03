package com.eclanarena.ratings;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResultFinalized;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.Elo;
import com.eclanarena.user.User;
import jakarta.annotation.PreDestroy;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Elo: E_A = 1 / (1 + 10^((R_B - R_A)/400)), R_A' = R_A + K (S_A - E_A); everyone starts at 1200.
 * Players move on every 1v1 game in a rated tournament (K 40 for the first 15 games, then 24).
 * Clans move on clan-vs-clan team results in rated tournaments (K 32). Walkovers and byes change nothing.
 * Only results the super admin approved count. Every change is stored in ratingEvents; any approval, change or void
 * replays everything from that match's time on a single background thread, merging requests that queue up.
 */
@Service
public class EloService {
    private static final Logger log = LoggerFactory.getLogger(EloService.class);

    private final MongoTemplate mongo;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    /** Lazy, to avoid a construction cycle; its ranking cache is dropped once a replay has written new ratings. */
    private final org.springframework.beans.factory.ObjectProvider<com.eclanarena.leaderboard.LeaderboardService> leaderboards;

    public EloService(MongoTemplate mongo, Repos.TournamentRepo tournaments, Repos.EntryRepo entries,
                      org.springframework.beans.factory.ObjectProvider<com.eclanarena.leaderboard.LeaderboardService> leaderboards) {
        this.mongo = mongo;
        this.tournaments = tournaments;
        this.entries = entries;
        this.leaderboards = leaderboards;
    }

    public static double expected(double ra, double rb) {
        return 1.0 / (1.0 + Math.pow(10, (rb - ra) / 400.0));
    }

    public static int playerK(int gamesPlayed) {
        return gamesPlayed < 15 ? 40 : 24;
    }

    public static final int CLAN_K = 32;

    /** Mutable rating state; backed by the database for incremental updates or memory for replays. */
    private static final class State {
        final Map<String, Elo> players = new HashMap<>();
        final Map<String, Elo> clans = new HashMap<>();
        final List<RatingEvent> events = new ArrayList<>();
    }

    // ---------- background replays ----------

    /** One worker thread: replays never interleave, and requests that pile up are merged into one. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread th = new Thread(r, "elo-replay");
        th.setDaemon(true);
        return th;
    });
    private final Object queueLock = new Object();
    private Instant queuedFrom; // earliest point any waiting request needs
    private boolean drainScheduled;

    /**
     * A result started or stopped counting (approved, approved result edited, voided). Runs after the
     * transaction commits so the worker sees the change; without transactions it runs straight away.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Order(30)
    public void onFinalized(MatchResultFinalized e) {
        if (e.matchId() == null) return;
        Tournament t = tournaments.findById(e.tournamentId()).orElse(null);
        if (t == null || !t.rated) return;
        requestReplay(e.playedAt() == null ? Instant.EPOCH : e.playedAt());
    }

    /** Queues a replay from {@code from}; queued requests coalesce to the earliest point. */
    public void requestReplay(Instant from) {
        synchronized (queueLock) {
            queuedFrom = queuedFrom == null || from.isBefore(queuedFrom) ? from : queuedFrom;
            if (drainScheduled) return;
            drainScheduled = true;
        }
        worker.execute(this::drain);
    }

    private void drain() {
        while (true) {
            Instant from;
            synchronized (queueLock) {
                from = queuedFrom;
                queuedFrom = null;
                if (from == null) {
                    drainScheduled = false;
                    return;
                }
            }
            try {
                replayFrom(from);
            } catch (RuntimeException ex) {
                // keep the worker alive; the next request or a full recompute repairs the ratings
                log.error("Elo replay from {} failed", from, ex);
            }
        }
    }

    @PreDestroy
    void shutdown() {
        worker.shutdown();
    }

    private List<String> clanIds(Match m) {
        List<String> out = new ArrayList<>();
        for (String eid : new String[]{m.homeEntryId, m.awayEntryId}) {
            if (eid == null) continue;
            entries.findById(eid).filter(x -> "CLAN".equals(x.type)).ifPresent(x -> out.add(x.refId));
        }
        return out;
    }

    private void apply(State s, Match m, Tournament t) {
        Instant at = m.playedAt == null ? Instant.now() : m.playedAt;
        List<Match.Game> games = new ArrayList<>(m.games);
        games.sort(Comparator.comparingInt(g -> g.order));
        for (Match.Game g : games) {
            if (g.homePlayerId == null || g.awayPlayerId == null || g.homePlayerId.equals(g.awayPlayerId)) continue;
            Elo a = s.players.computeIfAbsent(g.homePlayerId, k -> new Elo());
            Elo b = s.players.computeIfAbsent(g.awayPlayerId, k -> new Elo());
            double sa = g.homeGoals > g.awayGoals ? 1 : g.homeGoals < g.awayGoals ? 0 : 0.5;
            double ea = expected(a.rating, b.rating);
            double da = playerK(a.games) * (sa - ea);
            double db = playerK(b.games) * ((1 - sa) - (1 - ea));
            s.events.add(event("PLAYER", g.homePlayerId, m, t, g.order, a.rating, a.rating + da, at));
            s.events.add(event("PLAYER", g.awayPlayerId, m, t, g.order, b.rating, b.rating + db, at));
            a.rating += da;
            a.games++;
            b.rating += db;
            b.games++;
        }
        if ("CLAN".equals(t.participantType) && m.result != null && m.homeEntryId != null && m.awayEntryId != null) {
            List<String> cids = clanIds(m);
            if (cids.size() == 2) {
                Elo a = s.clans.computeIfAbsent(cids.get(0), k -> new Elo());
                Elo b = s.clans.computeIfAbsent(cids.get(1), k -> new Elo());
                double sa = "HOME".equals(m.result.winner) ? 1 : "AWAY".equals(m.result.winner) ? 0 : 0.5;
                double ea = expected(a.rating, b.rating);
                double da = CLAN_K * (sa - ea), db = -da;
                s.events.add(event("CLAN", cids.get(0), m, t, 0, a.rating, a.rating + da, at));
                s.events.add(event("CLAN", cids.get(1), m, t, 0, b.rating, b.rating + db, at));
                a.rating += da;
                a.games++;
                b.rating += db;
                b.games++;
            }
        }
    }

    private static RatingEvent event(String type, String id, Match m, Tournament t, int order, double before, double after,
                                     Instant at) {
        RatingEvent e = new RatingEvent();
        e.subjectType = type;
        e.subjectId = id;
        e.matchId = m.id;
        e.tournamentId = t.id;
        e.gameOrder = order;
        e.before = round(before);
        e.after = round(after);
        e.delta = round(after - before);
        e.occurredAt = at;
        return e;
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /**
     * Deletes rating events from {@code from} onward and replays every rated game after it in time order.
     * Replaying from Instant.EPOCH is a full recompute.
     */
    public synchronized void replayFrom(Instant from) {
        long started = System.currentTimeMillis();
        boolean full = !from.isAfter(Instant.EPOCH);
        Query removed = Query.query(Criteria.where("occurredAt").gte(from));
        // subjects whose stored rating may change: everyone in a removed event, plus everyone replayed below
        Set<String> touchedPlayers = new HashSet<>(mongo.findDistinct(
                Query.query(Criteria.where("occurredAt").gte(from).and("subjectType").is("PLAYER")), "subjectId", RatingEvent.class, String.class));
        Set<String> touchedClans = new HashSet<>(mongo.findDistinct(
                Query.query(Criteria.where("occurredAt").gte(from).and("subjectType").is("CLAN")), "subjectId", RatingEvent.class, String.class));
        mongo.remove(removed, RatingEvent.class);

        // state just before `from`: the last rating and the number of rated games per subject, folded in the database
        State s = new State();
        if (!full) {
            Aggregation agg = Aggregation.newAggregation(
                    Aggregation.match(Criteria.where("occurredAt").lt(from)),
                    Aggregation.sort(Sort.by("occurredAt", "matchId", "gameOrder")),
                    Aggregation.group("subjectType", "subjectId").last("after").as("rating").count().as("games"))
                    .withOptions(AggregationOptions.builder().allowDiskUse(true).build());
            for (Document d : mongo.aggregate(agg, RatingEvent.class, Document.class).getMappedResults()) {
                Document id = d.get("_id", Document.class);
                Map<String, Elo> map = "CLAN".equals(id.getString("subjectType")) ? s.clans : s.players;
                map.put(id.getString("subjectId"), new Elo(((Number) d.get("rating")).doubleValue(), ((Number) d.get("games")).intValue()));
            }
        }

        Set<String> rated = new HashSet<>();
        mongo.find(Query.query(Criteria.where("rated").is(true)), Tournament.class).forEach(t -> rated.add(t.id));
        Map<String, Tournament> tById = new HashMap<>();
        // only approved, played results move ratings
        Query q = Query.query(Criteria.where("status").is("COMPLETED").and("approval").is("APPROVED")
                        .and("playedAt").gte(from).and("tournamentId").in(rated))
                .with(Sort.by("playedAt", "_id"));
        for (Match m : mongo.find(q, Match.class)) {
            Tournament t = tById.computeIfAbsent(m.tournamentId, id -> mongo.findById(id, Tournament.class));
            if (t != null) apply(s, m, t);
        }
        for (RatingEvent ev : s.events) ("CLAN".equals(ev.subjectType) ? touchedClans : touchedPlayers).add(ev.subjectId);

        if (full) {
            // everyone without a replayed game goes back to a clean start
            mongo.updateMulti(Query.query(Criteria.where("_id").nin(s.players.keySet()).and("elo.games").gt(0)),
                    new Update().set("elo.rating", Elo.START).set("elo.games", 0), User.class);
            mongo.updateMulti(Query.query(Criteria.where("_id").nin(s.clans.keySet()).and("elo.games").gt(0)),
                    new Update().set("elo.rating", Elo.START).set("elo.games", 0), Clan.class);
            touchedPlayers.retainAll(s.players.keySet());
            touchedClans.retainAll(s.clans.keySet());
        }
        persistTouched(s, touchedPlayers, touchedClans);
        leaderboards.ifAvailable(com.eclanarena.leaderboard.LeaderboardService::invalidate);
        log.info("Elo replay from {} finished in {} ms ({} events)", from, System.currentTimeMillis() - started, s.events.size());
    }

    /** Writes the final rating of every touched subject; one with no games left goes back to the start. */
    private void persistTouched(State s, Set<String> players, Set<String> clans) {
        for (String id : players) {
            Elo e = s.players.getOrDefault(id, new Elo());
            mongo.updateFirst(Query.query(Criteria.where("_id").is(id)),
                    new Update().set("elo.rating", e.rating).set("elo.games", e.games), User.class);
        }
        for (String id : clans) {
            Elo e = s.clans.getOrDefault(id, new Elo());
            mongo.updateFirst(Query.query(Criteria.where("_id").is(id)),
                    new Update().set("elo.rating", e.rating).set("elo.games", e.games), Clan.class);
        }
        if (!s.events.isEmpty()) mongo.insertAll(s.events);
    }
}
