package com.clanarena.user;

import com.clanarena.clan.Clan;
import com.clanarena.common.ApiException;
import com.clanarena.common.Dto;
import com.clanarena.common.PageResponse;
import com.clanarena.common.Repos;
import com.clanarena.common.Views;
import com.clanarena.fixtures.RoundLabels;
import com.clanarena.leaderboard.LeaderboardService;
import com.clanarena.ratings.RatingEvent;
import com.clanarena.results.Match;
import com.clanarena.tournament.Entry;
import com.clanarena.tournament.Tournament;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Public player profiles, game history and Elo history. Emails are never exposed here. */
@Service
public class PlayerService {
    private final Repos.UserRepo users;
    private final MeService me;
    private final LeaderboardService leaderboards;
    private final MongoTemplate mongo;

    public PlayerService(Repos.UserRepo users, MeService me, LeaderboardService leaderboards, MongoTemplate mongo) {
        this.users = users;
        this.me = me;
        this.leaderboards = leaderboards;
        this.mongo = mongo;
    }

    private User find(String username) {
        return users.findByUsernameLower(username == null ? "" : username.toLowerCase(Locale.ROOT))
                .filter(u -> "ACTIVE".equals(u.status)).orElseThrow(() -> ApiException.notFound("Player"));
    }

    private static Criteria playedBy(String userId) {
        return new Criteria().orOperator(Criteria.where("games.homePlayerId").is(userId), Criteria.where("games.awayPlayerId").is(userId));
    }

    public Dto.PlayerProfile profile(String username) {
        User u = find(username);
        List<Dto.PlayerClan> clans = me.myMemberships(u.id).stream()
                .map(m -> new Dto.PlayerClan(m.clanSlug(), m.clanName(), m.logoUrl(), m.theme(), m.roles(), m.subteamName()))
                .toList();
        int played = 0, won = 0, drawn = 0, lost = 0;
        for (Match m : mongo.find(Query.query(Criteria.where("status").is("COMPLETED").andOperator(playedBy(u.id))), Match.class)) {
            for (Match.Game g : m.games) {
                int mine, theirs;
                if (u.id.equals(g.homePlayerId)) {
                    mine = g.homeGoals;
                    theirs = g.awayGoals;
                } else if (u.id.equals(g.awayPlayerId)) {
                    mine = g.awayGoals;
                    theirs = g.homeGoals;
                } else continue;
                played++;
                if (mine > theirs) won++;
                else if (mine < theirs) lost++;
                else drawn++;
            }
        }
        return new Dto.PlayerProfile(u.id, u.username, u.displayName, u.avatarUrl, u.platform, u.efootballId, u.createdAt,
                Views.eloInfo(u.elo), leaderboards.globalRank(u.id), new Dto.PlayerRecord(played, won, drawn, lost), clans,
                titles(u.id));
    }

    private List<Dto.TitleDto> titles(String userId) {
        List<Entry> mine = mongo.find(Query.query(new Criteria().orOperator(Criteria.where("roster").is(userId),
                Criteria.where("type").is("PLAYER").and("refId").is(userId))), Entry.class);
        if (mine.isEmpty()) return List.of();
        Map<String, Entry> byId = new HashMap<>();
        mine.forEach(e -> byId.put(e.id, e));
        List<Tournament> ts = mongo.find(Query.query(Criteria.where("status").is("COMPLETED")
                .orOperator(Criteria.where("winnerEntryId").in(byId.keySet()), Criteria.where("runnerUpEntryId").in(byId.keySet()))),
                Tournament.class);
        Map<String, String> clanSlug = new HashMap<>();
        mongo.find(Query.query(Criteria.where("_id").in(ts.stream().map(t -> t.hostClanId).toList())), Clan.class)
                .forEach(c -> clanSlug.put(c.id, c.slug));
        List<Dto.TitleDto> out = new ArrayList<>();
        for (Tournament t : ts) {
            String placement = byId.containsKey(t.winnerEntryId) ? "WINNER" : "RUNNER_UP";
            out.add(new Dto.TitleDto(t.id, t.name, t.slug, clanSlug.get(t.hostClanId), placement, t.completedAt));
        }
        out.sort((a, b) -> b.at() == null || a.at() == null ? 0 : b.at().compareTo(a.at()));
        return out;
    }

    public PageResponse<Dto.PlayerGame> games(String username, Integer page, Integer size) {
        User u = find(username);
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Query q = Query.query(Criteria.where("status").is("COMPLETED").andOperator(playedBy(u.id)))
                .with(Sort.by(Sort.Direction.DESC, "playedAt"));
        List<Match> ms = mongo.find(q, Match.class);
        // flatten to games
        List<Object[]> games = new ArrayList<>();
        for (Match m : ms) {
            for (Match.Game g : m.games) {
                if (u.id.equals(g.homePlayerId) || u.id.equals(g.awayPlayerId)) games.add(new Object[]{m, g});
            }
        }
        int from = Math.min(games.size(), p * s), to = Math.min(games.size(), from + s);
        List<Object[]> slice = games.subList(from, to);

        Set<String> tIds = new HashSet<>(), oppIds = new HashSet<>(), entryIds = new HashSet<>(), matchIds = new HashSet<>();
        for (Object[] x : slice) {
            Match m = (Match) x[0];
            Match.Game g = (Match.Game) x[1];
            tIds.add(m.tournamentId);
            matchIds.add(m.id);
            entryIds.add(m.homeEntryId);
            entryIds.add(m.awayEntryId);
            oppIds.add(u.id.equals(g.homePlayerId) ? g.awayPlayerId : g.homePlayerId);
        }
        Map<String, Tournament> ts = new HashMap<>();
        mongo.find(Query.query(Criteria.where("_id").in(tIds)), Tournament.class).forEach(t -> ts.put(t.id, t));
        Map<String, String> clanSlug = new HashMap<>();
        mongo.find(Query.query(Criteria.where("_id").in(ts.values().stream().map(t -> t.hostClanId).toList())), Clan.class)
                .forEach(c -> clanSlug.put(c.id, c.slug));
        Map<String, User> opps = new HashMap<>();
        users.findByIdIn(oppIds).forEach(x -> opps.put(x.id, x));
        Map<String, Entry> es = new HashMap<>();
        mongo.find(Query.query(Criteria.where("_id").in(entryIds)), Entry.class).forEach(e -> es.put(e.id, e));
        Map<String, Double> deltas = new HashMap<>();
        mongo.find(Query.query(Criteria.where("subjectType").is("PLAYER").and("subjectId").is(u.id).and("matchId").in(matchIds)),
                RatingEvent.class).forEach(ev -> deltas.put(ev.matchId + ":" + ev.gameOrder, ev.delta));

        List<Dto.PlayerGame> out = new ArrayList<>();
        for (Object[] x : slice) {
            Match m = (Match) x[0];
            Match.Game g = (Match.Game) x[1];
            Tournament t = ts.get(m.tournamentId);
            boolean home = u.id.equals(g.homePlayerId);
            String oppId = home ? g.awayPlayerId : g.homePlayerId;
            User opp = opps.get(oppId);
            Entry oppEntry = es.get(home ? m.awayEntryId : m.homeEntryId);
            String oppClan = oppEntry == null || "PLAYER".equals(oppEntry.type) ? null : oppEntry.displayName;
            int gf = home ? g.homeGoals : g.awayGoals, ga = home ? g.awayGoals : g.homeGoals;
            out.add(new Dto.PlayerGame(m.id, m.tournamentId, t == null ? "?" : t.name, t == null ? null : t.slug,
                    t == null ? null : clanSlug.get(t.hostClanId),
                    t == null ? "" : RoundLabels.shortLabel(m.stage, m.round, m.groupId, t.knockoutRounds), m.playedAt,
                    new Dto.Opponent(opp == null ? null : opp.username, opp == null ? "Unknown" : opp.displayName, oppClan),
                    gf, ga, gf > ga ? "W" : gf < ga ? "L" : "D", deltas.get(m.id + ":" + g.order)));
        }
        return new PageResponse<>(out, p, s, games.size());
    }

    public List<Dto.RatingPoint> ratingHistory(String username) {
        User u = find(username);
        List<RatingEvent> evs = mongo.find(Query.query(Criteria.where("subjectType").is("PLAYER").and("subjectId").is(u.id))
                .with(Sort.by("occurredAt", "gameOrder")), RatingEvent.class);
        List<Dto.RatingPoint> out = new ArrayList<>();
        out.add(new Dto.RatingPoint(evs.isEmpty() ? u.createdAt : evs.get(0).occurredAt, Elo.START));
        evs.forEach(e -> out.add(new Dto.RatingPoint(e.occurredAt, e.after)));
        return out;
    }

    /** Player picker search by username or display name. */
    public List<Dto.UserLite> search(String q) {
        if (q == null || q.trim().length() < 2) return List.of();
        String rx = Pattern.quote(q.trim());
        Query query = Query.query(Criteria.where("status").is("ACTIVE")
                .orOperator(Criteria.where("username").regex("^" + rx, "i"), Criteria.where("displayName").regex(rx, "i")))
                .limit(10);
        return mongo.find(query, User.class).stream().map(Views::userLite).toList();
    }
}
