package com.eclanarena.fixtures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure fixture algorithms (no I/O), so they are easy to unit test.
 *  - League: circle-method round robin; odd counts get a bye; double round robin mirrors home and away.
 *  - Knockout: bracket size is the next power of two; byes go to the top seeds.
 *  - Groups: snake seeding; group winners meet runners-up from other groups.
 */
public final class FixtureGenerator {
    private FixtureGenerator() {}

    public record Pairing(String home, String away) {}

    /** A knockout tie in round 1 (home/away may be null for a bye) or later (both null until filled). */
    public record Tie(int round, int position, String slot, String home, String away, String nextSlot, String nextSide) {}

    public static List<List<Pairing>> roundRobin(List<String> entries, boolean doubleRoundRobin) {
        List<String> teams = new ArrayList<>(entries);
        if (teams.size() < 2) return List.of();
        if (teams.size() % 2 == 1) teams.add(null); // bye
        int n = teams.size();
        int rounds = n - 1;
        List<List<Pairing>> out = new ArrayList<>();
        List<String> rotating = new ArrayList<>(teams.subList(1, n));
        String fixed = teams.get(0);
        for (int r = 0; r < rounds; r++) {
            List<Pairing> round = new ArrayList<>();
            List<String> current = new ArrayList<>();
            current.add(fixed);
            current.addAll(rotating);
            for (int i = 0; i < n / 2; i++) {
                String a = current.get(i);
                String b = current.get(n - 1 - i);
                if (a == null || b == null) continue;
                // alternate home advantage so nobody is always home
                boolean swap = (i == 0) ? (r % 2 == 1) : (i % 2 == 1);
                round.add(swap ? new Pairing(b, a) : new Pairing(a, b));
            }
            out.add(round);
            Collections.rotate(rotating, 1);
        }
        if (doubleRoundRobin) {
            int single = out.size();
            for (int r = 0; r < single; r++) {
                out.add(out.get(r).stream().map(p -> new Pairing(p.away(), p.home())).toList());
            }
        }
        return out;
    }

    public static int nextPowerOfTwo(int n) {
        int size = 1;
        while (size < n) size <<= 1;
        return Math.max(size, 2);
    }

    public static int log2(int powerOfTwo) {
        return Integer.numberOfTrailingZeros(powerOfTwo);
    }

    /** Seed numbers in bracket order, e.g. 8 -> [1,8,4,5,2,7,3,6], so seeds 1 and 2 can only meet in the final. */
    public static List<Integer> bracketOrder(int size) {
        List<Integer> order = new ArrayList<>(List.of(1, 2));
        while (order.size() < size) {
            int n = order.size() * 2;
            List<Integer> next = new ArrayList<>();
            for (int s : order) {
                next.add(s);
                next.add(n + 1 - s);
            }
            order = next;
        }
        return order;
    }

    /**
     * Builds every tie of the bracket. {@code seeded} is ordered by seed (index 0 = seed 1).
     * When {@code groupOf} is given, first-round pairs from the same group are swapped apart where possible.
     */
    public static List<Tie> knockout(List<String> seeded, Map<String, String> groupOf) {
        int size = nextPowerOfTwo(seeded.size());
        int rounds = log2(size);
        List<Integer> order = bracketOrder(size);
        List<String[]> firstRound = new ArrayList<>();
        for (int i = 0; i < size; i += 2) {
            String a = seedAt(seeded, order.get(i));
            String b = seedAt(seeded, order.get(i + 1));
            // keep the better seed at home; a bye always sits on the away side
            if (a == null && b != null) {
                a = b;
                b = null;
            }
            firstRound.add(new String[]{a, b});
        }
        if (groupOf != null) separateGroups(firstRound, groupOf);

        List<Tie> ties = new ArrayList<>();
        for (int round = 1; round <= rounds; round++) {
            int count = size >> round;
            for (int pos = 1; pos <= count; pos++) {
                String slot = slot(round, pos);
                String nextSlot = round == rounds ? null : slot(round + 1, (pos + 1) / 2);
                String nextSide = round == rounds ? null : (pos % 2 == 1 ? "HOME" : "AWAY");
                String home = null, away = null;
                if (round == 1) {
                    home = firstRound.get(pos - 1)[0];
                    away = firstRound.get(pos - 1)[1];
                }
                ties.add(new Tie(round, pos, slot, home, away, nextSlot, nextSide));
            }
        }
        return ties;
    }

    public static String slot(int round, int position) {
        return "R" + round + "-" + position;
    }

    private static String seedAt(List<String> seeded, int seed) {
        return seed <= seeded.size() ? seeded.get(seed - 1) : null;
    }

    private static void separateGroups(List<String[]> pairs, Map<String, String> groupOf) {
        for (int i = 0; i < pairs.size(); i++) {
            if (!clash(pairs.get(i), groupOf)) continue;
            for (int j = 0; j < pairs.size(); j++) {
                if (i == j) continue;
                String[] a = pairs.get(i), b = pairs.get(j);
                String[] na = {a[0], b[1]}, nb = {b[0], a[1]};
                if (!clash(na, groupOf) && !clash(nb, groupOf)) {
                    pairs.set(i, na);
                    pairs.set(j, nb);
                    break;
                }
            }
        }
    }

    private static boolean clash(String[] p, Map<String, String> groupOf) {
        return p[0] != null && p[1] != null && Objects.equals(groupOf.get(p[0]), groupOf.get(p[1]));
    }

    /** Snake seeding into groups A, B, C...: 1-2-3-4 then 8-7-6-5, etc. */
    public static Map<String, List<String>> snakeGroups(List<String> seeded, int groupCount) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (int g = 0; g < groupCount; g++) groups.put(groupName(g), new ArrayList<>());
        for (int i = 0; i < seeded.size(); i++) {
            int row = i / groupCount;
            int col = i % groupCount;
            int g = row % 2 == 0 ? col : groupCount - 1 - col;
            groups.get(groupName(g)).add(seeded.get(i));
        }
        return groups;
    }

    public static String groupName(int index) {
        return String.valueOf((char) ('A' + index));
    }

    /**
     * Knockout seeding from group tables: all winners first (group order), then runners-up rotated by one
     * group, and so on, so winners tend to meet runners-up from other groups.
     */
    public static List<String> seedFromGroups(Map<String, List<String>> rankedByGroup, int advancePerGroup) {
        List<String> groups = new ArrayList<>(rankedByGroup.keySet());
        List<String> seeded = new ArrayList<>();
        for (int rank = 0; rank < advancePerGroup; rank++) {
            List<String> rotated = new ArrayList<>(groups);
            Collections.rotate(rotated, -rank);
            List<String> tier = new ArrayList<>();
            for (String g : rotated) {
                List<String> table = rankedByGroup.get(g);
                if (rank < table.size()) tier.add(table.get(rank));
            }
            if (rank % 2 == 1) Collections.reverse(tier);
            seeded.addAll(tier);
        }
        return seeded;
    }
}
