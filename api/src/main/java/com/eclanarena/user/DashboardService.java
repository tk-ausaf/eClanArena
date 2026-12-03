package com.eclanarena.user;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.leaderboard.LeaderboardService;
import com.eclanarena.membership.JoinRequest;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.OverviewService;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentService;
import com.eclanarena.tournament.TournamentViews;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Data for the player home page. */
@Service
public class DashboardService {
    private final MeService me;
    private final LeaderboardService leaderboards;
    private final MongoTemplate mongo;
    private final Repos.JoinRequestRepo requests;
    private final Repos.ClanRepo clans;
    private final TournamentService tournaments;
    private final TournamentViews views;
    private final OverviewService overview;

    public DashboardService(MeService me, LeaderboardService leaderboards, MongoTemplate mongo, Repos.JoinRequestRepo requests,
                            Repos.ClanRepo clans, TournamentService tournaments, TournamentViews views, OverviewService overview) {
        this.me = me;
        this.leaderboards = leaderboards;
        this.mongo = mongo;
        this.requests = requests;
        this.clans = clans;
        this.tournaments = tournaments;
        this.views = views;
        this.overview = overview;
    }

    public Dto.Dashboard dashboard() {
        User u = me.current();
        List<Dto.MyMembership> memberships = me.myMemberships(u.id);

        // my live entries in ongoing tournaments
        List<Entry> mine = mongo.find(Query.query(Criteria.where("status").is("ACCEPTED")
                .orOperator(Criteria.where("roster").is(u.id), Criteria.where("type").is("PLAYER").and("refId").is(u.id))), Entry.class);
        Map<String, Tournament> ongoing = new HashMap<>();
        if (!mine.isEmpty()) {
            mongo.find(Query.query(Criteria.where("_id").in(mine.stream().map(e -> e.tournamentId).toList()).and("status").is("ONGOING")),
                    Tournament.class).forEach(t -> ongoing.put(t.id, t));
        }
        // all my scheduled matches in ongoing tournaments in one query
        Map<String, Entry> entryByTournament = new HashMap<>();
        List<String> myEntryIds = new ArrayList<>();
        for (Entry e : mine) {
            if (!ongoing.containsKey(e.tournamentId)) continue;
            entryByTournament.put(e.tournamentId, e);
            myEntryIds.add(e.id);
        }
        List<Match> due = myEntryIds.isEmpty() ? List.of() : mongo.find(Query.query(Criteria.where("status").is("SCHEDULED")
                        .and("tournamentId").in(entryByTournament.keySet())
                        .and("homeEntryId").ne(null).and("awayEntryId").ne(null)
                        .orOperator(Criteria.where("homeEntryId").in(myEntryIds), Criteria.where("awayEntryId").in(myEntryIds)))
                .with(Sort.by(Sort.Direction.ASC, "deadline")), Match.class);
        due = new ArrayList<>(due);
        due.sort(Comparator.comparing((Match m) -> m.deadline == null ? Instant.MAX : m.deadline));
        Dto.MyMatch next = null;
        if (!due.isEmpty()) {
            Match m = due.get(0);
            Tournament t = ongoing.get(m.tournamentId);
            Clan clan = clans.findById(t.hostClanId).orElse(null);
            if (clan != null) {
                TournamentViews.Ctx c = views.ctx(t, clan, List.of(m));
                next = overview.myMatchDto(t, c, m, entryByTournament.get(t.id), u.id);
            }
        }

        // open tournaments: closed registrations filtered in the query, host clans and entry counts loaded in batches
        Instant now = Instant.now();
        List<Tournament> candidates = mongo.find(Query.query(Criteria.where("status").is("REGISTRATION")
                        .orOperator(Criteria.where("registrationClosesAt").is(null), Criteria.where("registrationClosesAt").gt(now)))
                .with(Sort.by(Sort.Direction.ASC, "registrationClosesAt")).limit(60), Tournament.class);
        Map<String, Clan> clanById = new HashMap<>();
        clans.findByIdIn(candidates.stream().map(t -> t.hostClanId).collect(Collectors.toSet()))
                .forEach(c -> clanById.put(c.id, c));
        List<Dto.TournamentSummary> open = new ArrayList<>();
        List<Object[]> enterable = new ArrayList<>();
        for (Tournament t : candidates) {
            Clan clan = clanById.get(t.hostClanId);
            if (clan == null || !clan.active()) continue;
            if (!Boolean.TRUE.equals(tournaments.canEnter(t, clan))) continue;
            enterable.add(new Object[]{t, clan});
            if (enterable.size() >= 10) break;
        }
        Map<String, Long> counts = entryCounts(enterable.stream().map(x -> ((Tournament) x[0]).id).toList());
        for (Object[] x : enterable) {
            Tournament t = (Tournament) x[0];
            open.add(views.summary(t, (Clan) x[1], counts.getOrDefault(t.id, 0L), true));
        }

        List<Dto.PendingRequest> pending = new ArrayList<>();
        List<JoinRequest> reqs = requests.findByUserIdAndStatus(u.id, "PENDING");
        Map<String, Clan> reqClans = new HashMap<>();
        if (!reqs.isEmpty()) clans.findByIdIn(reqs.stream().map(r -> r.clanId).collect(Collectors.toSet()))
                .forEach(c -> reqClans.put(c.id, c));
        for (JoinRequest r : reqs) {
            Clan c = reqClans.get(r.clanId);
            if (c != null) pending.add(new Dto.PendingRequest(c.slug, r.id));
        }
        Elo e = u.elo == null ? new Elo() : u.elo;
        var stats = new Dto.DashboardStats(e.rounded(), e.provisional(), leaderboards.globalRank(u.id), memberships.size(), due.size());
        return new Dto.Dashboard(stats, next, memberships, open, pending);
    }

    /** PENDING + ACCEPTED entry counts for many tournaments in one aggregation. */
    private Map<String, Long> entryCounts(List<String> tournamentIds) {
        Map<String, Long> out = new HashMap<>();
        if (tournamentIds.isEmpty()) return out;
        List<Document> pipeline = List.of(
                new Document("$match", new Document("tournamentId", new Document("$in", tournamentIds))
                        .append("status", new Document("$in", List.of("PENDING", "ACCEPTED")))),
                new Document("$group", new Document("_id", "$tournamentId").append("n", new Document("$sum", 1))));
        for (Document d : mongo.getCollection(mongo.getCollectionName(Entry.class)).aggregate(pipeline)) {
            out.put(d.getString("_id"), ((Number) d.get("n")).longValue());
        }
        return out;
    }
}
