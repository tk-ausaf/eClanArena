package com.clanarena.user;

import com.clanarena.clan.Clan;
import com.clanarena.common.Dto;
import com.clanarena.common.Repos;
import com.clanarena.leaderboard.LeaderboardService;
import com.clanarena.membership.JoinRequest;
import com.clanarena.results.Match;
import com.clanarena.tournament.Entry;
import com.clanarena.tournament.OverviewService;
import com.clanarena.tournament.Tournament;
import com.clanarena.tournament.TournamentService;
import com.clanarena.tournament.TournamentViews;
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
import java.util.Set;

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
        List<Match> due = new ArrayList<>();
        Map<String, Entry> entryByTournament = new HashMap<>();
        for (Entry e : mine) {
            if (!ongoing.containsKey(e.tournamentId)) continue;
            entryByTournament.put(e.tournamentId, e);
            due.addAll(mongo.find(Query.query(Criteria.where("tournamentId").is(e.tournamentId).and("status").is("SCHEDULED")
                    .orOperator(Criteria.where("homeEntryId").is(e.id), Criteria.where("awayEntryId").is(e.id))), Match.class)
                    .stream().filter(m -> m.homeEntryId != null && m.awayEntryId != null).toList());
        }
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

        List<Dto.TournamentSummary> open = new ArrayList<>();
        Map<String, Clan> clanCache = new HashMap<>();
        for (Tournament t : mongo.find(Query.query(Criteria.where("status").is("REGISTRATION"))
                .with(Sort.by(Sort.Direction.ASC, "registrationClosesAt")).limit(60), Tournament.class)) {
            if (t.registrationClosesAt != null && t.registrationClosesAt.isBefore(Instant.now())) continue;
            Clan clan = clanCache.computeIfAbsent(t.hostClanId, id -> clans.findById(id).orElse(null));
            if (clan == null || !clan.active()) continue;
            Boolean can = tournaments.canEnter(t, clan);
            if (!Boolean.TRUE.equals(can)) continue;
            long count = mongo.count(Query.query(Criteria.where("tournamentId").is(t.id).and("status").in("PENDING", "ACCEPTED")), Entry.class);
            open.add(views.summary(t, clan, count, true));
            if (open.size() >= 10) break;
        }

        List<Dto.PendingRequest> pending = new ArrayList<>();
        for (JoinRequest r : requests.findByUserIdAndStatus(u.id, "PENDING")) {
            clans.findById(r.clanId).ifPresent(c -> pending.add(new Dto.PendingRequest(c.slug, r.id)));
        }
        Elo e = u.elo == null ? new Elo() : u.elo;
        var stats = new Dto.DashboardStats(e.rounded(), e.provisional(), leaderboards.globalRank(u.id), memberships.size(), due.size());
        return new Dto.Dashboard(stats, next, memberships, open, pending);
    }

    @SuppressWarnings("unused")
    private static Set<String> none() {
        return Set.of();
    }
}
