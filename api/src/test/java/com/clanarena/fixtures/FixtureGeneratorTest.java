package com.clanarena.fixtures;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FixtureGeneratorTest {

    private static List<String> ids(int n) {
        return java.util.stream.IntStream.rangeClosed(1, n).mapToObj(i -> "e" + i).toList();
    }

    @Test
    void roundRobinEvenPlaysEveryPairOnce() {
        var rounds = FixtureGenerator.roundRobin(ids(4), false);
        assertThat(rounds).hasSize(3);
        Set<String> pairs = new HashSet<>();
        for (var r : rounds) {
            assertThat(r).hasSize(2);
            Set<String> inRound = new HashSet<>();
            for (var p : r) {
                assertThat(inRound.add(p.home())).isTrue();
                assertThat(inRound.add(p.away())).isTrue();
                String key = p.home().compareTo(p.away()) < 0 ? p.home() + p.away() : p.away() + p.home();
                assertThat(pairs.add(key)).as("pair %s once", key).isTrue();
            }
        }
        assertThat(pairs).hasSize(6);
    }

    @Test
    void roundRobinOddAddsBye() {
        var rounds = FixtureGenerator.roundRobin(ids(5), false);
        assertThat(rounds).hasSize(5);
        assertThat(rounds.stream().mapToInt(List::size).sum()).isEqualTo(10);
        rounds.forEach(r -> assertThat(r).hasSize(2));
    }

    @Test
    void doubleRoundRobinMirrorsHomeAndAway() {
        var rounds = FixtureGenerator.roundRobin(ids(4), true);
        assertThat(rounds).hasSize(6);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < rounds.get(i).size(); j++) {
                assertThat(rounds.get(i + 3).get(j).home()).isEqualTo(rounds.get(i).get(j).away());
            }
        }
    }

    @Test
    void bracketOrderKeepsTopSeedsApart() {
        assertThat(FixtureGenerator.bracketOrder(8)).containsExactly(1, 8, 4, 5, 2, 7, 3, 6);
    }

    @Test
    void knockoutGivesByesToTopSeeds() {
        var ties = FixtureGenerator.knockout(ids(6), null);
        var first = ties.stream().filter(t -> t.round() == 1).toList();
        assertThat(first).hasSize(4);
        var byes = first.stream().filter(t -> t.away() == null).map(FixtureGenerator.Tie::home).toList();
        assertThat(byes).containsExactlyInAnyOrder("e1", "e2");
        assertThat(ties.stream().filter(t -> t.round() == 3)).hasSize(1);
        assertThat(first.get(0).nextSlot()).isEqualTo("R2-1");
        assertThat(first.get(0).nextSide()).isEqualTo("HOME");
        assertThat(first.get(1).nextSide()).isEqualTo("AWAY");
    }

    @Test
    void snakeSeedingBalancesGroups() {
        Map<String, List<String>> groups = FixtureGenerator.snakeGroups(ids(8), 2);
        assertThat(groups.get("A")).containsExactly("e1", "e4", "e5", "e8");
        assertThat(groups.get("B")).containsExactly("e2", "e3", "e6", "e7");
    }

    @Test
    void groupWinnersAvoidOwnRunnersUp() {
        Map<String, List<String>> ranked = new java.util.LinkedHashMap<>();
        ranked.put("A", List.of("a1", "a2"));
        ranked.put("B", List.of("b1", "b2"));
        ranked.put("C", List.of("c1", "c2"));
        ranked.put("D", List.of("d1", "d2"));
        List<String> seeded = FixtureGenerator.seedFromGroups(ranked, 2);
        Map<String, String> groupOf = new HashMap<>();
        ranked.forEach((g, l) -> l.forEach(x -> groupOf.put(x, g)));
        var first = FixtureGenerator.knockout(seeded, groupOf).stream().filter(t -> t.round() == 1).toList();
        for (var t : first) assertThat(groupOf.get(t.home())).isNotEqualTo(groupOf.get(t.away()));
    }
}
