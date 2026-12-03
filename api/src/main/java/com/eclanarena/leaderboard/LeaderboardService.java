package com.eclanarena.leaderboard;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.Membership;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResultFinalized;
import com.eclanarena.results.MatchResultRecorded;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.Elo;
import com.eclanarena.user.User;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Global and clan leaderboards. The global player ranking is cached and refreshed by MatchResultRecorded,
 * so pages read a ready-made list. Players with fewer than 5 rated games are provisional and unranked.
 */
@Service
public class LeaderboardService {
    private static final long TTL_MS = 60_000;

    private final MongoTemplate mongo;
    private final Repos.MembershipRepo memberships;
    private final Repos.ClanRepo clans;
    private final Repos.SubteamRepo subteams;
    private final ClanAccess access;
    private final Views views;

    private volatile List<User> ranked = null;
    private volatile long rankedAt = 0;

    public LeaderboardService(MongoTemplate mongo, Repos.MembershipRepo memberships, Repos.ClanRepo clans,
                              Repos.SubteamRepo subteams, ClanAccess access, Views views) {
        this.mongo = mongo;
        this.memberships = memberships;
        this.clans = clans;
        this.subteams = subteams;
        this.access = access;
        this.views = views;
    }

    @EventListener
    @Order(50)
    public void onResult(MatchResultRecorded e) {
        ranked = null;
    }

    /** Elo only changes once a result is approved, reopened or voided, so the ranking cache is dropped then too. */
    @EventListener
    @Order(50)
    public void onFinalized(MatchResultFinalized e) {
        ranked = null;
    }

    /** Lets the Elo replay (which may run in the background) drop the cache once it has written new ratings. */
    public void invalidate() {
        ranked = null;
    }

    /** Ranked (non-provisional, active) players, best first. */
    private List<User> rankedPlayers() {
        List<User> r = ranked;
        if (r == null || System.currentTimeMillis() - rankedAt > TTL_MS) {
            Query q = Query.query(Criteria.where("status").is("ACTIVE").and("elo.games").gte(Elo.PROVISIONAL_GAMES))
                    .with(Sort.by(Sort.Direction.DESC, "elo.rating").and(Sort.by(Sort.Direction.DESC, "elo.games")));
            q.fields().include("username", "displayName", "avatarUrl", "elo", "platform", "primaryClanId", "status");
            r = mongo.find(q, User.class);
            ranked = r;
            rankedAt = System.currentTimeMillis();
        }
        return r;
    }

    public Integer globalRank(String userId) {
        List<User> r = rankedPlayers();
        for (int i = 0; i < r.size(); i++) if (r.get(i).id.equals(userId)) return i + 1;
        return null;
    }

    public Map<String, Integer> globalRanks() {
        Map<String, Integer> out = new HashMap<>();
        List<User> r = rankedPlayers();
        for (int i = 0; i < r.size(); i++) out.put(r.get(i).id, i + 1);
        return out;
    }

    public Dto.PlayerLeaderboard players(String platform, String clanSlug, Integer page, Integer size) {
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        List<User> list = rankedPlayers();
        if (platform != null && !platform.isBlank() && !"ALL".equalsIgnoreCase(platform)) {
            list = list.stream().filter(u -> platform.equals(u.platform)).toList();
        }
        if (clanSlug != null && !clanSlug.isBlank() && !"all".equalsIgnoreCase(clanSlug)) {
            Clan clan = access.clanBySlug(clanSlug);
            Set<String> ids = new HashSet<>();
            memberships.findByClanIdAndStatus(clan.id, "ACTIVE").forEach(m -> ids.add(m.userId));
            list = list.stream().filter(u -> ids.contains(u.id)).toList();
        }
        int from = Math.min(list.size(), p * s), to = Math.min(list.size(), from + s);
        List<User> pageUsers = list.subList(from, to);

        // primary clan per user (chosen, else first joined) and extra clan count
        Set<String> ids = new HashSet<>();
        pageUsers.forEach(u -> ids.add(u.id));
        Map<String, List<Membership>> byUser = new HashMap<>();
        if (!ids.isEmpty()) {
            mongo.find(Query.query(Criteria.where("userId").in(ids).and("status").is("ACTIVE"))
                    .with(Sort.by("joinedAt")), Membership.class).forEach(m -> byUser.computeIfAbsent(m.userId, k -> new ArrayList<>()).add(m));
        }
        Set<String> clanIds = new HashSet<>();
        byUser.values().forEach(ms -> ms.forEach(m -> clanIds.add(m.clanId)));
        Map<String, Clan> clanMap = new HashMap<>();
        clans.findByIdIn(clanIds).forEach(c -> clanMap.put(c.id, c));

        List<Dto.PlayerLeaderboardRow> rows = new ArrayList<>();
        for (int i = 0; i < pageUsers.size(); i++) {
            User u = pageUsers.get(i);
            List<Membership> ms = byUser.getOrDefault(u.id, List.of()).stream().filter(m -> clanMap.containsKey(m.clanId)
                    && clanMap.get(m.clanId).active()).toList();
            Membership primary = ms.stream().filter(m -> m.clanId.equals(u.primaryClanId)).findFirst()
                    .orElse(ms.isEmpty() ? null : ms.get(0));
            Clan pc = primary == null ? null : clanMap.get(primary.clanId);
            rows.add(new Dto.PlayerLeaderboardRow(from + i + 1, Views.userLite(u),
                    pc == null ? null : new Dto.LbClan(pc.slug, pc.name, pc.theme == null ? null : pc.theme.primary),
                    Math.max(0, ms.size() - 1), u.platform, u.elo.games, u.elo.rounded()));
        }
        Dto.MeRank me = null;
        String uid = CurrentUser.idOrNull();
        if (uid != null) {
            Integer rank = null;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(uid)) {
                    rank = i + 1;
                    break;
                }
            }
            User self = mongo.findById(uid, User.class);
            if (self != null) me = new Dto.MeRank(rank, self.elo.rounded(), rank == null ? null : (rank - 1) / s);
        }
        return new Dto.PlayerLeaderboard(rows, p, s, list.size(), me);
    }

    public PageResponse<Dto.ClanLeaderboardRow> clans(Integer page, Integer size) {
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Query q = Query.query(Criteria.where("status").is("ACTIVE"));
        long total = mongo.count(q, Clan.class);
        q.with(Sort.by(Sort.Direction.DESC, "elo.rating").and(Sort.by(Sort.Direction.DESC, "elo.games")).and(Sort.by("name")))
                .skip((long) p * s).limit(s);
        List<Clan> found = mongo.find(q, Clan.class);
        List<Dto.ClanLeaderboardRow> rows = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            Clan c = found.get(i);
            rows.add(new Dto.ClanLeaderboardRow(p * s + i + 1, Views.clanLite(c), c.memberCount, c.elo.games, c.elo.rounded()));
        }
        return new PageResponse<>(rows, p, s, total);
    }

    // ---------- clan leaderboards ----------

    public Dto.ClanLeaderboard clanBoard(String slug, String type, Integer top) {
        Clan clan = access.clanBySlug(slug);
        int limit = top == null || top <= 0 ? Integer.MAX_VALUE : top;
        return switch (type == null ? "players" : type) {
            case "titles" -> new Dto.ClanLeaderboard("titles", titles(clan).stream().limit(limit).toList());
            case "subteams" -> new Dto.ClanLeaderboard("subteams", subteamBoard(clan).stream().limit(limit).toList());
            case "players" -> new Dto.ClanLeaderboard("players", clanPlayers(clan).stream().limit(limit).toList());
            default -> throw ApiException.validation("Type must be players, titles or subteams.");
        };
    }

    private List<Dto.ClanPlayerRow> clanPlayers(Clan clan) {
        List<Membership> ms = memberships.findByClanIdAndStatus(clan.id, "ACTIVE");
        Map<String, User> us = views.usersById(ms.stream().map(m -> m.userId).toList());
        Map<String, String> teamName = new HashMap<>();
        subteams.findByClanIdOrderByNameAsc(clan.id).forEach(t -> teamName.put(t.id, t.name));
        Map<String, Integer> ranks = globalRanks();
        List<Object[]> rows = new ArrayList<>();
        for (Membership m : ms) {
            User u = us.get(m.userId);
            if (u != null) rows.add(new Object[]{u, m.subteamId == null ? null : teamName.get(m.subteamId)});
        }
        rows.sort(Comparator.comparing((Object[] r) -> ((User) r[0]).elo.provisional())
                .thenComparing(r -> -((User) r[0]).elo.rating)
                .thenComparing(r -> -((User) r[0]).elo.games));
        List<Dto.ClanPlayerRow> out = new ArrayList<>();
        int rank = 0;
        for (Object[] r : rows) {
            User u = (User) r[0];
            Integer myRank = u.elo.provisional() ? null : ++rank;
            out.add(new Dto.ClanPlayerRow(myRank, Views.userLite(u), (String) r[1], u.elo.games, ranks.get(u.id)));
        }
        return out;
    }

    private List<Dto.ClanTitleRow> titles(Clan clan) {
        List<Tournament> done = mongo.find(Query.query(Criteria.where("hostClanId").is(clan.id).and("status").is("COMPLETED")),
                Tournament.class);
        Map<String, int[]> counts = new LinkedHashMap<>();
        Set<String> placed = new HashSet<>();
        for (Tournament t : done) {
            if (t.winnerEntryId != null) placed.add(t.winnerEntryId);
            if (t.runnerUpEntryId != null) placed.add(t.runnerUpEntryId);
        }
        Map<String, Entry> entryById = new HashMap<>();
        if (!placed.isEmpty()) mongo.find(Query.query(Criteria.where("_id").in(placed)), Entry.class).forEach(e -> entryById.put(e.id, e));
        for (Tournament t : done) {
            credit(counts, entryById.get(t.winnerEntryId), 0);
            credit(counts, entryById.get(t.runnerUpEntryId), 1);
        }
        Set<String> members = new HashSet<>();
        memberships.findByClanIdAndStatus(clan.id, "ACTIVE").forEach(m -> members.add(m.userId));
        Map<String, User> us = views.usersById(counts.keySet());
        return counts.entrySet().stream().filter(e -> members.contains(e.getKey()) && us.containsKey(e.getKey()))
                .map(e -> new Dto.ClanTitleRow(Views.userLite(us.get(e.getKey())), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingInt((Dto.ClanTitleRow r) -> -r.titles()).thenComparingInt(r -> -r.runnerUps()))
                .toList();
    }

    private static void credit(Map<String, int[]> counts, Entry e, int slot) {
        if (e == null) return;
        List<String> players = "PLAYER".equals(e.type) ? List.of(e.refId) : e.roster;
        for (String p : players) counts.computeIfAbsent(p, k -> new int[2])[slot]++;
    }

    /**
     * Subteam table across all tournaments, in three queries: the clan's subteam entries, their tournaments' points
     * settings, and the counted results. Only approved results (and walkovers) count, like standings.
     */
    private List<Dto.ClanSubteamRow> subteamBoard(Clan clan) {
        List<Subteam> teams = subteams.findByClanIdOrderByNameAsc(clan.id);
        if (teams.isEmpty()) return List.of();
        Query eq = Query.query(Criteria.where("type").is("SUBTEAM").and("refId").in(teams.stream().map(t -> t.id).toList()));
        eq.fields().include("tournamentId", "refId");
        Map<String, Entry> entryById = new HashMap<>();
        mongo.find(eq, Entry.class).forEach(e -> entryById.put(e.id, e));

        Map<String, Tournament> tById = new HashMap<>();
        Map<String, int[]> stats = new HashMap<>(); // subteamId -> p, w, d, l, gd, pts
        if (!entryById.isEmpty()) {
            Query tq = Query.query(Criteria.where("_id").in(entryById.values().stream().map(e -> e.tournamentId).collect(Collectors.toSet())));
            tq.fields().include("points");
            mongo.find(tq, Tournament.class).forEach(t -> tById.put(t.id, t));

            Set<String> eids = entryById.keySet();
            Query mq = Query.query(new Criteria().andOperator(
                    new Criteria().orOperator(Criteria.where("homeEntryId").in(eids), Criteria.where("awayEntryId").in(eids)),
                    Criteria.where("status").in("COMPLETED", "WALKOVER").and("approval").is("APPROVED"),
                    Criteria.where("result").ne(null)));
            mq.fields().include("tournamentId", "homeEntryId", "awayEntryId", "result");
            for (Match m : mongo.find(mq, Match.class)) {
                Tournament t = tById.get(m.tournamentId);
                if (t == null) continue;
                for (String eid : new String[]{m.homeEntryId, m.awayEntryId}) {
                    Entry e = entryById.get(eid);
                    if (e == null) continue;
                    boolean home = eid.equals(m.homeEntryId);
                    int mine = home ? m.result.homeScore : m.result.awayScore, theirs = home ? m.result.awayScore : m.result.homeScore;
                    int gf = home ? m.result.homeGoals : m.result.awayGoals, ga = home ? m.result.awayGoals : m.result.homeGoals;
                    int[] s = stats.computeIfAbsent(e.refId, k -> new int[6]);
                    s[0]++;
                    s[4] += gf - ga;
                    if (mine > theirs) {
                        s[1]++;
                        s[5] += t.points.win;
                    } else if (mine < theirs) {
                        s[3]++;
                        s[5] += t.points.loss;
                    } else {
                        s[2]++;
                        s[5] += t.points.draw;
                    }
                }
            }
        }
        List<Dto.ClanSubteamRow> out = new ArrayList<>();
        for (Subteam st : teams) {
            int[] s = stats.getOrDefault(st.id, new int[6]);
            out.add(new Dto.ClanSubteamRow(st.id, st.name, st.slug, s[0], s[1], s[2], s[3], s[4], s[5]));
        }
        out.sort(Comparator.comparingInt((Dto.ClanSubteamRow r) -> -r.points()).thenComparingInt(r -> -r.goalDiff()));
        return out;
    }
}
