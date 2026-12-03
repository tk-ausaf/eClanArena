package com.eclanarena.tournament;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.fixtures.FixtureGenerator;
import com.eclanarena.fixtures.FixtureService;
import com.eclanarena.leaderboard.StandingsService;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.results.BracketService;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResultFinalized;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Moves a tournament forward after results: group stage to knockout, and completion with winner badges. */
@Service
public class TournamentProgress {
    private final Repos.TournamentRepo tournaments;
    private final Repos.MatchRepo matches;
    private final Repos.EntryRepo entries;
    private final FixtureService fixtures;
    private final BracketService brackets;
    private final StandingsService standings;
    private final NotificationService notifications;
    private final MongoTemplate mongo;

    public TournamentProgress(Repos.TournamentRepo tournaments, Repos.MatchRepo matches, Repos.EntryRepo entries,
                              FixtureService fixtures, BracketService brackets, StandingsService standings,
                              NotificationService notifications, MongoTemplate mongo) {
        this.tournaments = tournaments;
        this.matches = matches;
        this.entries = entries;
        this.fixtures = fixtures;
        this.brackets = brackets;
        this.standings = standings;
        this.notifications = notifications;
        this.mongo = mongo;
    }

    /**
     * Runs when a result starts or stops counting. The knockout draw waits until every group match is approved
     * (or void), and completion until the league is fully approved or the final is approved.
     */
    @EventListener
    @Order(40)
    public void onFinalized(MatchResultFinalized e) {
        Tournament t = tournaments.findById(e.tournamentId()).orElse(null);
        if (t == null || !("ONGOING".equals(t.status) || "COMPLETED".equals(t.status))) return;
        List<Match> all = matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id);
        if ("GROUPS_THEN_KNOCKOUT".equals(t.structure) && !t.knockoutGenerated) {
            boolean groupsDone = all.stream().filter(m -> "GROUP".equals(m.stage)).allMatch(TournamentProgress::settled);
            if (groupsDone) generateKnockout(t);
            return;
        }
        checkCompletion(t, matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id));
    }

    private static boolean settled(Match m) {
        return m.settled();
    }

    private void generateKnockout(Tournament t) {
        Map<String, List<String>> ranked = new LinkedHashMap<>();
        for (int g = 0; g < t.groups.count; g++) {
            String name = FixtureGenerator.groupName(g);
            ranked.put(name, standings.ranked(t.id, name));
        }
        List<String> seeded = FixtureGenerator.seedFromGroups(ranked, t.groups.advancePerGroup);
        Map<String, String> groupOf = new HashMap<>();
        ranked.forEach((g, ids) -> ids.forEach(id -> groupOf.put(id, g)));
        List<Match> ko = new ArrayList<>();
        int rounds = fixtures.addKnockout(t, ko, seeded, groupOf, Instant.now(), 0);
        matches.saveAll(ko);
        t.knockoutRounds = rounds;
        t.totalRounds = t.groupRounds + rounds;
        t.knockoutGenerated = true;
        tournaments.save(t);
        Set<String> qualified = new java.util.HashSet<>(seeded);
        for (Entry x : entries.findByTournamentIdAndStatusIn(t.id, Set.of("ACCEPTED"))) {
            if (!qualified.contains(x.id)) {
                x.status = "ELIMINATED";
                entries.save(x);
            }
        }
        brackets.advanceByes(t);
        Clan clan = mongo.findById(t.hostClanId, Clan.class);
        notifications.notify(rosterPlayers(t, seeded), "FIXTURES_PUBLISHED",
                "Knockout draw is out for " + t.name, link(t, clan), Map.of("tournamentId", t.id));
    }

    private void checkCompletion(Tournament t, List<Match> all) {
        String winner = null, runnerUp = null;
        boolean done;
        if ("LEAGUE".equals(t.structure)) {
            done = !all.isEmpty() && all.stream().allMatch(TournamentProgress::settled);
            if (done) {
                List<String> table = standings.ranked(t.id, null);
                winner = table.isEmpty() ? null : table.get(0);
                runnerUp = table.size() > 1 ? table.get(1) : null;
            }
        } else {
            String finalSlot = FixtureGenerator.slot(t.knockoutRounds, 1);
            List<Match> fin = all.stream().filter(m -> finalSlot.equals(m.bracketSlot)).toList();
            Match decider = BracketService.deciding(new ArrayList<>(fin.stream()
                    .sorted(java.util.Comparator.comparingInt(m -> m.leg)).toList()));
            // a voided final still names who goes through; otherwise the final's result must be approved
            done = decider != null && decider.settled() && !"BYE".equals(decider.status)
                    && decider.result != null && decider.result.winnerEntryId != null;
            if (done) {
                winner = decider.result.winnerEntryId;
                runnerUp = winner.equals(decider.homeEntryId) ? decider.awayEntryId : decider.homeEntryId;
            }
        }
        if ("COMPLETED".equals(t.status)) {
            if (done && !Objects.equals(winner, t.winnerEntryId)) {
                adjustTitles(t, t.winnerEntryId, -1);
                adjustTitles(t, winner, +1);
                t.winnerEntryId = winner;
                t.runnerUpEntryId = runnerUp;
                tournaments.save(t);
            } else if (done && !Objects.equals(runnerUp, t.runnerUpEntryId)) {
                t.runnerUpEntryId = runnerUp;
                tournaments.save(t);
            }
            return;
        }
        if (!done) return;
        t.status = "COMPLETED";
        t.completedAt = Instant.now();
        t.winnerEntryId = winner;
        t.runnerUpEntryId = runnerUp;
        tournaments.save(t);
        adjustTitles(t, winner, +1);
        Clan clan = mongo.findById(t.hostClanId, Clan.class);
        Entry w = winner == null ? null : entries.findById(winner).orElse(null);
        List<String> everyone = rosterPlayers(t, entries.findByTournamentIdAndStatusIn(t.id, Set.of("ACCEPTED", "ELIMINATED"))
                .stream().map(x -> x.id).toList());
        notifications.notify(everyone, "TOURNAMENT_COMPLETED",
                t.name + " is complete" + (w == null ? "" : ". Winner: " + w.displayName), link(t, clan),
                Map.of("tournamentId", t.id));
    }

    /** Clan titles count clan-vs-clan tournament wins. */
    private void adjustTitles(Tournament t, String entryId, int delta) {
        if (entryId == null || !"CLAN".equals(t.participantType)) return;
        entries.findById(entryId).ifPresent(x -> mongo.updateFirst(Query.query(Criteria.where("_id").is(x.refId)),
                new Update().inc("titles", delta), Clan.class));
    }

    private List<String> rosterPlayers(Tournament t, List<String> entryIds) {
        Set<String> out = new LinkedHashSet<>();
        for (Entry x : entries.findByIdIn(entryIds)) {
            if ("PLAYER".equals(x.type)) out.add(x.refId);
            else out.addAll(x.roster);
        }
        return new ArrayList<>(out);
    }

    public static String link(Tournament t, Clan clan) {
        return "/" + (clan == null ? "" : clan.slug) + "/tournaments/" + t.slug;
    }
}
