package com.eclanarena.fixtures;

/** Human labels for rounds: "Round 2", "Group A - Round 1", "Quarter-finals", "Final". */
public final class RoundLabels {
    private RoundLabels() {}

    public static String label(String stage, int round, String groupId, int knockoutRounds) {
        if ("KNOCKOUT".equals(stage)) return knockout(round, knockoutRounds);
        if ("GROUP".equals(stage)) return "Group " + groupId + " - Round " + round;
        return "Round " + round;
    }

    public static String knockout(int round, int knockoutRounds) {
        int fromEnd = knockoutRounds - round; // 0 = final
        return switch (fromEnd) {
            case 0 -> "Final";
            case 1 -> "Semi-finals";
            case 2 -> "Quarter-finals";
            default -> "Round of " + (1 << (fromEnd + 1));
        };
    }

    /** Short form for lists and copy text: R2, QF, SF, F, GA R1. */
    public static String shortLabel(String stage, int round, String groupId, int knockoutRounds) {
        if ("KNOCKOUT".equals(stage)) {
            int fromEnd = knockoutRounds - round;
            return switch (fromEnd) {
                case 0 -> "F";
                case 1 -> "SF";
                case 2 -> "QF";
                default -> "R" + (1 << (fromEnd + 1));
            };
        }
        if ("GROUP".equals(stage)) return "G" + groupId + " R" + round;
        return "R" + round;
    }

    public static String ordinal(int n) {
        int mod100 = n % 100;
        if (mod100 >= 11 && mod100 <= 13) return n + "th";
        return switch (n % 10) {
            case 1 -> n + "st";
            case 2 -> n + "nd";
            case 3 -> n + "rd";
            default -> n + "th";
        };
    }
}
