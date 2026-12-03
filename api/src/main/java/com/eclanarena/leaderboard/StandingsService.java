package com.eclanarena.leaderboard;

import com.eclanarena.common.Repos;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResultFinalized;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * League and group tables, cached in the standings collection and rebuilt from approved results whenever one starts
 * or stops counting (approval, edit of an approved result, void).
 * Order: points, head-to-head points among the tied, games difference, goal difference, goals scored, name.
 */
@Service
public class StandingsService {
    private final Repos.MatchRepo matches;
    private final Repos.EntryRepo entries;
    private final Repos.TournamentRepo tournaments;
    private final MongoTemplate mongo;

    public StandingsService(Repos.MatchRepo matches, Repos.EntryRepo entries, Repos.TournamentRepo tournaments,
                            MongoTemplate mongo) {
        this.matches = matches;
        this.entries = entries;
        this.tournaments = tournaments;
        this.mongo = mongo;
    }

    /** Tables count approved results only, so they follow approvals, approved edits and voids. */
    @EventListener
    @Order(20)
    public void onFinalized(MatchResultFinalized e) {
        tournaments.findById(e.tournamentId()).ifPresent(this::recompute);
    }

    public void recompute(Tournament t) {
        if ("KNOCKOUT".equals(t.structure)) return;
        List<Match> stageMatches = matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id).stream()
                .filter(m -> "LEAGUE".equals(m.stage) || "GROUP".equals(m.stage)).toList();
        List<Match> all = stageMatches.stream().filter(Match::counts).toList();
        // entries that retired mid-tournament keep their row so results already played against them still stand
        Set<String> inMatches = new java.util.HashSet<>();
        stageMatches.forEach(m -> {
            if (m.homeEntryId != null) inMatches.add(m.homeEntryId);
            if (m.awayEntryId != null) inMatches.add(m.awayEntryId);
        });
        List<Entry> es = entries.findByTournamentIdAndStatusIn(t.id, Set.of("ACCEPTED", "ELIMINATED", "WITHDRAWN")).stream()
                .filter(x -> !"WITHDRAWN".equals(x.status) || inMatches.contains(x.id)).toList();
        Map<String, String> nameOf = new HashMap<>();
        es.forEach(x -> nameOf.put(x.id, x.displayName));

        Map<String, List<Entry>> byGroup = new TreeMap<>(Comparator.nullsFirst(Comparator.<String>naturalOrder()));
        for (Entry x : es) {
            String g = "GROUPS_THEN_KNOCKOUT".equals(t.structure) ? x.groupId : null;
            if ("GROUPS_THEN_KNOCKOUT".equals(t.structure) && g == null) continue;
            byGroup.computeIfAbsent(g, k -> new ArrayList<>()).add(x);
        }
        for (var group : byGroup.entrySet()) {
            String g = group.getKey();
            List<Match> gm = all.stream().filter(m -> Objects.equals(m.groupId, g)).toList();
            List<Standing.Row> rows = table(t, group.getValue().stream().map(x -> x.id).toList(), gm, nameOf);
            Query q = Query.query(Criteria.where("tournamentId").is(t.id).and("groupId").is(g));
            Standing s = mongo.findOne(q, Standing.class);
            if (s == null) {
                s = new Standing();
                s.tournamentId = t.id;
                s.groupId = g;
            }
            s.rows = rows;
            s.updatedAt = Instant.now();
            mongo.save(s);
        }
    }

    /** Builds a sorted table for the given entries from the given matches. */
    public static List<Standing.Row> table(Tournament t, List<String> entryIds, List<Match> ms, Map<String, String> nameOf) {
        Map<String, Standing.Row> rows = new LinkedHashMap<>();
        for (String id : entryIds) {
            Standing.Row r = new Standing.Row();
            r.entryId = id;
            rows.put(id, r);
        }
        List<Match> played = ms.stream().filter(m -> ("COMPLETED".equals(m.status) || "WALKOVER".equals(m.status)) && m.result != null)
                .sorted(Comparator.comparingInt((Match m) -> m.round).thenComparing(m -> m.playedAt == null ? Instant.EPOCH : m.playedAt))
                .toList();
        for (Match m : played) {
            Standing.Row h = rows.get(m.homeEntryId), a = rows.get(m.awayEntryId);
            if (h == null || a == null) continue;
            apply(t, h, m.result.homeScore, m.result.awayScore, m.result.homeGoals, m.result.awayGoals);
            apply(t, a, m.result.awayScore, m.result.homeScore, m.result.awayGoals, m.result.homeGoals);
        }
        List<Standing.Row> list = new ArrayList<>(rows.values());
        list.sort(Comparator.comparingInt((Standing.Row r) -> -r.points));
        // resolve ties on points with head-to-head, then the remaining keys
        List<Standing.Row> sorted = new ArrayList<>();
        int i = 0;
        while (i < list.size()) {
            int j = i;
            while (j < list.size() && list.get(j).points == list.get(i).points) j++;
            List<Standing.Row> tied = new ArrayList<>(list.subList(i, j));
            if (tied.size() > 1) {
                Map<String, Integer> h2h = headToHead(t, tied, played);
                tied.sort(Comparator.comparingInt((Standing.Row r) -> -h2h.getOrDefault(r.entryId, 0))
                        .thenComparingInt(r -> -r.gamesDiff())
                        .thenComparingInt(r -> -r.goalDiff())
                        .thenComparingInt(r -> -r.goalsFor)
                        .thenComparing(r -> nameOf.getOrDefault(r.entryId, ""), String.CASE_INSENSITIVE_ORDER));
            }
            sorted.addAll(tied);
            i = j;
        }
        for (Standing.Row r : sorted) {
            if (r.form.size() > 5) r.form = new ArrayList<>(r.form.subList(r.form.size() - 5, r.form.size()));
        }
        return sorted;
    }

    private static void apply(Tournament t, Standing.Row r, int score, int against, int goals, int goalsAgainst) {
        r.played++;
        r.gamesFor += score;
        r.gamesAgainst += against;
        r.goalsFor += goals;
        r.goalsAgainst += goalsAgainst;
        if (score > against) {
            r.won++;
            r.points += t.points.win;
            r.form.add("W");
        } else if (score < against) {
            r.lost++;
            r.points += t.points.loss;
            r.form.add("L");
        } else {
            r.drawn++;
            r.points += t.points.draw;
            r.form.add("D");
        }
    }

    private static Map<String, Integer> headToHead(Tournament t, List<Standing.Row> tied, List<Match> played) {
        Set<String> ids = new java.util.HashSet<>();
        tied.forEach(r -> ids.add(r.entryId));
        Map<String, Integer> pts = new HashMap<>();
        for (Match m : played) {
            if (!ids.contains(m.homeEntryId) || !ids.contains(m.awayEntryId)) continue;
            int hs = m.result.homeScore, as = m.result.awayScore;
            pts.merge(m.homeEntryId, hs > as ? t.points.win : hs < as ? t.points.loss : t.points.draw, Integer::sum);
            pts.merge(m.awayEntryId, as > hs ? t.points.win : as < hs ? t.points.loss : t.points.draw, Integer::sum);
        }
        return pts;
    }

    public List<Standing> tables(String tournamentId) {
        return mongo.find(Query.query(Criteria.where("tournamentId").is(tournamentId))
                .with(org.springframework.data.domain.Sort.by("groupId")), Standing.class);
    }

    /** Ranked entry ids for a group (or the league when groupId is null). */
    public List<String> ranked(String tournamentId, String groupId) {
        Standing s = mongo.findOne(Query.query(Criteria.where("tournamentId").is(tournamentId).and("groupId").is(groupId)),
                Standing.class);
        return s == null ? List.of() : s.rows.stream().map(r -> r.entryId).toList();
    }
}
