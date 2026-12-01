package com.clanarena.leaderboard;

import com.clanarena.results.Match;
import com.clanarena.tournament.Tournament;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class StandingsTableTest {

    private static Match played(String home, String away, int hs, int as, int round) {
        Match m = new Match();
        m.homeEntryId = home;
        m.awayEntryId = away;
        m.round = round;
        m.status = "COMPLETED";
        Match.Result r = new Match.Result();
        r.homeScore = hs;
        r.awayScore = as;
        r.homeGoals = hs * 2;
        r.awayGoals = as * 2;
        m.result = r;
        return m;
    }

    @Test
    void pointsThenHeadToHead() {
        Tournament t = new Tournament();
        // A and B both finish on 3 points; A beat B, so A ranks higher despite a worse games difference
        var ms = List.of(played("A", "B", 1, 0, 1), played("B", "C", 3, 0, 2));
        var rows = StandingsService.table(t, List.of("A", "B", "C"), ms, Map.of("A", "A", "B", "B", "C", "C"));
        assertThat(rows).extracting(r -> r.entryId).containsExactly("A", "B", "C");
        assertThat(rows.get(0).points).isEqualTo(3);
        assertThat(rows.get(1).gamesDiff()).isGreaterThan(rows.get(0).gamesDiff());
        assertThat(rows.get(1).form).containsExactly("L", "W");
    }

    @Test
    void drawsGivePointEach() {
        Tournament t = new Tournament();
        var rows = StandingsService.table(t, List.of("A", "B"), List.of(played("A", "B", 1, 1, 1)), Map.of());
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.points).isEqualTo(1);
            assertThat(r.drawn).isEqualTo(1);
        });
    }
}
