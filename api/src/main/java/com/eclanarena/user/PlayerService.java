package com.eclanarena.user;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.fixtures.RoundLabels;
import com.eclanarena.leaderboard.LeaderboardService;
import com.eclanarena.ratings.RatingEvent;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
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

    public Dto.PlayerProfile profile(String username) {
        User u = find(username);
        List<Dto.PlayerClan> clans = me.myMemberships(u.id).stream()
                .map(m -> new Dto.PlayerClan(m.clanSlug(), m.clanName(), m.logoUrl(), m.theme(), m.roles(), m.subteamName()))
                .toList();
        // win/draw/loss totals computed in the database instead of loading every match
        Document eq = new Document("$eq", List.of("$games.homePlayerId", u.id));
        // only results the super admin approved count towards the record
        List<Document> pipeline = new ArrayList<>(gamesOf(u.id));
        pipeline.add(1, new Document("$match", new Document("approval", "APPROVED")));
        pipeline.add(new Document("$project", new Document("mine", new Document("$cond", List.of(eq, "$games.homeGoals", "$games.awayGoals")))
                .append("theirs", new Document("$cond", List.of(eq, "$games.awayGoals", "$games.homeGoals")))));
        pipeline.add(new Document("$group", new Document("_id", null)
                .append("played", new Document("$sum", 1))
                .append("won", new Document("$sum", new Document("$cond", List.of(new Document("$gt", List.of("$mine", "$theirs")), 1, 0))))
                .append("lost", new Document("$sum", new Document("$cond", List.of(new Document("$lt", List.of("$mine", "$theirs")), 1, 0))))));
        Document agg = matchCollection().aggregate(pipeline).first();
        int played = agg == null ? 0 : agg.getInteger("played", 0);
        int won = agg == null ? 0 : agg.getInteger("won", 0);
        int lost = agg == null ? 0 : agg.getInteger("lost", 0);
        return new Dto.PlayerProfile(u.id, u.username, u.displayName, u.avatarUrl, u.platform, u.efootballId, u.createdAt,
                Views.eloInfo(u.elo), leaderboards.globalRank(u.id), new Dto.PlayerRecord(played, won, played - won - lost, lost),
                clans, titles(u.id));
    }

    private MongoCollection<Document> matchCollection() {
        return mongo.getCollection(mongo.getCollectionName(Match.class));
    }

    /** Pipeline prefix: one document per completed game the user played, newest match first. */
    private static List<Document> gamesOf(String userId) {
        Document byUser = new Document("$or", List.of(new Document("games.homePlayerId", userId),
                new Document("games.awayPlayerId", userId)));
        return List.of(
                new Document("$match", new Document("status", "COMPLETED").append("$or", byUser.get("$or"))),
                new Document("$sort", new Document("playedAt", -1).append("_id", -1)),
                new Document("$unwind", "$games"),
                new Document("$match", byUser));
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
        // flatten to games and page in the database; each row comes back as a Match holding just that one game
        List<Document> pipeline = new ArrayList<>(gamesOf(u.id));
        pipeline.add(new Document("$facet", new Document("total", List.of(new Document("$count", "n")))
                .append("page", List.of(
                        new Document("$skip", (long) p * s),
                        new Document("$limit", s),
                        new Document("$project", new Document("tournamentId", 1).append("stage", 1).append("round", 1)
                                .append("groupId", 1).append("homeEntryId", 1).append("awayEntryId", 1)
                                .append("playedAt", 1).append("status", 1).append("games", List.of("$games")))))));
        Document facet = matchCollection().aggregate(pipeline).first();
        List<Document> totalDocs = facet == null ? List.of() : facet.getList("total", Document.class);
        long totalGames = totalDocs.isEmpty() ? 0 : ((Number) totalDocs.get(0).get("n")).longValue();
        List<Object[]> slice = new ArrayList<>();
        if (facet != null) {
            for (Document d : facet.getList("page", Document.class)) {
                Match m = mongo.getConverter().read(Match.class, d);
                if (!m.games.isEmpty()) slice.add(new Object[]{m, m.games.get(0)});
            }
        }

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
        return new PageResponse<>(out, p, s, totalGames);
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
