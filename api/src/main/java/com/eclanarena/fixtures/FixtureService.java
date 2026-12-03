package com.eclanarena.fixtures;

import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns fixture plans into unsaved Match documents. */
@Service
public class FixtureService {

    public record Plan(List<Match> matches, int groupRounds, int knockoutRounds, Map<String, String> groupOf) {}

    /** Entries must already be sorted by seed. */
    public Plan plan(Tournament t, List<Entry> seeded, Instant base) {
        List<String> ids = seeded.stream().map(e -> e.id).toList();
        List<Match> out = new ArrayList<>();
        boolean doubleRr = t.matchFormat.legs == 2 || t.doubleRoundRobin;
        switch (t.structure) {
            case "LEAGUE" -> {
                List<List<FixtureGenerator.Pairing>> rounds = FixtureGenerator.roundRobin(ids, doubleRr);
                addRoundRobin(t, out, rounds, "LEAGUE", null, base);
                return new Plan(out, rounds.size(), 0, Map.of());
            }
            case "KNOCKOUT" -> {
                int koRounds = addKnockout(t, out, ids, null, base, 0);
                return new Plan(out, 0, koRounds, Map.of());
            }
            default -> {
                int groupCount = t.groups.count;
                Map<String, List<String>> groups = FixtureGenerator.snakeGroups(ids, groupCount);
                Map<String, String> groupOf = new LinkedHashMap<>();
                int maxRounds = 0;
                for (var g : groups.entrySet()) {
                    g.getValue().forEach(id -> groupOf.put(id, g.getKey()));
                    List<List<FixtureGenerator.Pairing>> rounds = FixtureGenerator.roundRobin(g.getValue(), doubleRr);
                    addRoundRobin(t, out, rounds, "GROUP", g.getKey(), base);
                    maxRounds = Math.max(maxRounds, rounds.size());
                }
                int qualifiers = groupCount * t.groups.advancePerGroup;
                int koRounds = FixtureGenerator.log2(FixtureGenerator.nextPowerOfTwo(qualifiers));
                return new Plan(out, maxRounds, koRounds, groupOf);
            }
        }
    }

    private void addRoundRobin(Tournament t, List<Match> out, List<List<FixtureGenerator.Pairing>> rounds, String stage,
                               String groupId, Instant base) {
        for (int r = 0; r < rounds.size(); r++) {
            for (FixtureGenerator.Pairing p : rounds.get(r)) {
                Match m = new Match();
                m.tournamentId = t.id;
                m.stage = stage;
                m.round = r + 1;
                m.groupId = groupId;
                m.homeEntryId = p.home();
                m.awayEntryId = p.away();
                m.deadline = deadline(t, base, r + 1);
                out.add(m);
            }
        }
    }

    /**
     * Adds every knockout match (both legs when legs == 2). Round-one byes are stored as BYE matches with
     * the present entry as winner; the caller advances them.
     *
     * @param roundOffset rounds played before the knockout (group stage), for deadlines
     */
    public int addKnockout(Tournament t, List<Match> out, List<String> seeded, Map<String, String> groupOf, Instant base,
                           int roundOffset) {
        List<FixtureGenerator.Tie> ties = FixtureGenerator.knockout(seeded, groupOf);
        int rounds = ties.stream().mapToInt(FixtureGenerator.Tie::round).max().orElse(1);
        boolean twoLegs = t.matchFormat.legs == 2;
        for (FixtureGenerator.Tie tie : ties) {
            boolean bye = tie.round() == 1 && (tie.home() == null || tie.away() == null);
            // the final is always a single match
            int legs = (twoLegs && !bye && tie.round() < rounds) ? 2 : 1;
            for (int leg = 1; leg <= legs; leg++) {
                Match m = new Match();
                m.tournamentId = t.id;
                m.stage = "KNOCKOUT";
                m.round = tie.round();
                m.bracketSlot = tie.slot();
                m.leg = leg;
                m.homeEntryId = leg == 1 ? tie.home() : tie.away();
                m.awayEntryId = leg == 1 ? tie.away() : tie.home();
                m.nextSlot = tie.nextSlot();
                m.nextSide = tie.nextSide();
                m.deadline = deadline(t, base, roundOffset + (tie.round() - 1) * legs + leg);
                if (bye) {
                    String present = tie.home() != null ? tie.home() : tie.away();
                    m.homeEntryId = present;
                    m.awayEntryId = null;
                    m.status = "BYE";
                    Match.Result r = new Match.Result();
                    r.winner = "HOME";
                    r.winnerEntryId = present;
                    r.decidedBy = "BYE";
                    m.result = r;
                    m.deadline = null;
                }
                out.add(m);
            }
        }
        return rounds;
    }

    public static Instant deadline(Tournament t, Instant base, int round) {
        int days = Math.max(1, t.roundIntervalDays);
        return base.plus(Duration.ofDays((long) days * round));
    }

    /** Legs per tie for a knockout round. */
    public static int legsFor(Tournament t, int round) {
        return t.matchFormat.legs == 2 && round < t.knockoutRounds ? 2 : 1;
    }
}
