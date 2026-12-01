package com.clanarena.ratings;

import com.clanarena.clan.Clan;
import com.clanarena.common.Repos;
import com.clanarena.results.Match;
import com.clanarena.results.MatchResultRecorded;
import com.clanarena.tournament.Entry;
import com.clanarena.tournament.Tournament;
import com.clanarena.user.Elo;
import com.clanarena.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Elo: E_A = 1 / (1 + 10^((R_B - R_A)/400)), R_A' = R_A + K (S_A - E_A); everyone starts at 1200.
 * Players move on every 1v1 game in a rated tournament (K 40 for the first 15 games, then 24).
 * Clans move on clan-vs-clan team results in rated tournaments (K 32). Walkovers and byes change nothing.
 * Every change is stored in ratingEvents; editing a past result replays everything from that point.
 */
@Service
public class EloService {
    private static final Logger log = LoggerFactory.getLogger(EloService.class);

    private final MongoTemplate mongo;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;

    public EloService(MongoTemplate mongo, Repos.TournamentRepo tournaments, Repos.EntryRepo entries) {
        this.mongo = mongo;
        this.tournaments = tournaments;
        this.entries = entries;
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

    @EventListener
    @Order(30)
    public void onResult(MatchResultRecorded e) {
        if (e.edit()) {
            replayFrom(e.replayFrom() == null ? Instant.EPOCH : e.replayFrom());
            return;
        }
        Tournament t = tournaments.findById(e.tournamentId()).orElse(null);
        Match m = mongo.findById(e.matchId(), Match.class);
        if (t == null || m == null || !t.rated || !"COMPLETED".equals(m.status)) return;
        State s = new State();
        loadCurrent(s, m, t);
        apply(s, m, t);
        persist(s, true);
    }

    private void loadCurrent(State s, Match m, Tournament t) {
        Set<String> pids = new HashSet<>();
        m.games.forEach(g -> {
            pids.add(g.homePlayerId);
            pids.add(g.awayPlayerId);
        });
        for (User u : mongo.find(Query.query(Criteria.where("_id").in(pids)), User.class)) {
            s.players.put(u.id, u.elo == null ? new Elo() : new Elo(u.elo.rating, u.elo.games));
        }
        if ("CLAN".equals(t.participantType)) {
            for (String cid : clanIds(m)) {
                Clan c = mongo.findById(cid, Clan.class);
                if (c != null) s.clans.put(c.id, c.elo == null ? new Elo() : new Elo(c.elo.rating, c.elo.games));
            }
        }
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

    private void persist(State s, boolean onlyTouched) {
        for (var p : s.players.entrySet()) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(p.getKey())),
                    new Update().set("elo.rating", p.getValue().rating).set("elo.games", p.getValue().games), User.class);
        }
        for (var c : s.clans.entrySet()) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(c.getKey())),
                    new Update().set("elo.rating", c.getValue().rating).set("elo.games", c.getValue().games), Clan.class);
        }
        if (!s.events.isEmpty()) mongo.insertAll(s.events);
    }

    /**
     * Deletes rating events from {@code from} onward and replays every rated game after it in time order.
     * Replaying from Instant.EPOCH is a full recompute.
     */
    public synchronized void replayFrom(Instant from) {
        long started = System.currentTimeMillis();
        mongo.remove(Query.query(Criteria.where("occurredAt").gte(from)), RatingEvent.class);

        State s = new State();
        // state just before `from`: fold the surviving events
        Query before = Query.query(Criteria.where("occurredAt").lt(from)).with(Sort.by("occurredAt", "matchId", "gameOrder"));
        for (RatingEvent ev : mongo.find(before, RatingEvent.class)) {
            Map<String, Elo> map = "CLAN".equals(ev.subjectType) ? s.clans : s.players;
            Elo e = map.computeIfAbsent(ev.subjectId, k -> new Elo());
            e.rating = ev.after;
            e.games++;
        }
        List<RatingEvent> kept = new ArrayList<>();

        Set<String> rated = new HashSet<>();
        mongo.find(Query.query(Criteria.where("rated").is(true)), Tournament.class).forEach(t -> rated.add(t.id));
        Map<String, Tournament> tById = new HashMap<>();
        Query q = Query.query(Criteria.where("status").is("COMPLETED").and("playedAt").gte(from).and("tournamentId").in(rated))
                .with(Sort.by("playedAt", "_id"));
        for (Match m : mongo.find(q, Match.class)) {
            Tournament t = tById.computeIfAbsent(m.tournamentId, id -> mongo.findById(id, Tournament.class));
            if (t != null) apply(s, m, t);
        }
        kept.addAll(s.events);
        s.events.clear();
        s.events.addAll(kept);

        // everyone not mentioned anymore goes back to a clean start
        mongo.updateMulti(Query.query(Criteria.where("_id").nin(s.players.keySet()).and("elo.games").gt(0)),
                new Update().set("elo.rating", Elo.START).set("elo.games", 0), User.class);
        mongo.updateMulti(Query.query(Criteria.where("_id").nin(s.clans.keySet()).and("elo.games").gt(0)),
                new Update().set("elo.rating", Elo.START).set("elo.games", 0), Clan.class);
        persist(s, false);
        log.info("Elo replay from {} finished in {} ms ({} events)", from, System.currentTimeMillis() - started, kept.size());
    }
}
