package com.eclanarena.results;

import com.eclanarena.common.ApiException;
import com.eclanarena.tournament.Tournament;

import java.util.List;

/**
 * Turns 1v1 game scores into a team result (pure logic).
 * Games won: a drawn game counts for neither side. Goal aggregate: goals summed across games.
 * In a knockout a level score goes to the tie break: goal aggregate, a decider game, or a host decision
 * with a written note. Two-legged ties add both legs before the tie break.
 */
public final class MatchResolver {
    private MatchResolver() {}

    public record Score(int home, int away, int homeGoals, int awayGoals) {}

    public static Score score(List<Match.Game> games, String decideBy) {
        int hw = 0, aw = 0, hg = 0, ag = 0;
        for (Match.Game g : games) {
            if (g.decider) continue;
            hg += g.homeGoals;
            ag += g.awayGoals;
            if (g.homeGoals > g.awayGoals) hw++;
            else if (g.awayGoals > g.homeGoals) aw++;
        }
        return "GOAL_AGGREGATE".equals(decideBy) ? new Score(hg, ag, hg, ag) : new Score(hw, aw, hg, ag);
    }

    /**
     * Resolves one match. {@code knockoutTie} is true when this match decides a knockout tie (single-leg
     * knockout, or the second leg). For a second leg, {@code firstLeg} holds the first leg's result
     * seen from this match's home side (i.e. already swapped).
     */
    public static Match.Result resolve(Tournament.MatchFormat format, List<Match.Game> games, boolean knockoutTie,
                                       Score firstLegForThisHome, String tieBreakWinner, String tieBreakNote,
                                       String homeEntryId, String awayEntryId) {
        Score s = score(games, format.decideBy);
        Match.Result r = new Match.Result();
        r.homeScore = s.home();
        r.awayScore = s.away();
        r.homeGoals = s.homeGoals();
        r.awayGoals = s.awayGoals();
        r.decidedBy = format.decideBy;
        r.winner = s.home() > s.away() ? "HOME" : s.away() > s.home() ? "AWAY" : "DRAW";

        if (!knockoutTie) {
            r.winnerEntryId = "HOME".equals(r.winner) ? homeEntryId : "AWAY".equals(r.winner) ? awayEntryId : null;
            return r;
        }

        int aggHome = s.home(), aggAway = s.away(), goalsHome = s.homeGoals(), goalsAway = s.awayGoals();
        if (firstLegForThisHome != null) {
            aggHome += firstLegForThisHome.home();
            aggAway += firstLegForThisHome.away();
            goalsHome += firstLegForThisHome.homeGoals();
            goalsAway += firstLegForThisHome.awayGoals();
        }
        String tieWinner = null;
        if (aggHome != aggAway) {
            tieWinner = aggHome > aggAway ? "HOME" : "AWAY";
            if (firstLegForThisHome != null) r.decidedBy = "AGGREGATE";
        } else if ("GOAL_AGGREGATE".equals(format.tieBreak) && goalsHome != goalsAway) {
            tieWinner = goalsHome > goalsAway ? "HOME" : "AWAY";
            r.decidedBy = "GOAL_AGGREGATE";
        } else {
            Match.Game decider = games.stream().filter(g -> g.decider).findFirst().orElse(null);
            if (decider != null && decider.homeGoals != decider.awayGoals) {
                tieWinner = decider.homeGoals > decider.awayGoals ? "HOME" : "AWAY";
                r.decidedBy = "DECIDER_GAME";
            } else if (decider != null) {
                throw ApiException.unprocessable("TIE_UNRESOLVED", "A decider game can't end level.", "games");
            } else if (("HOME".equals(tieBreakWinner) || "AWAY".equals(tieBreakWinner))
                    && tieBreakNote != null && !tieBreakNote.isBlank()) {
                tieWinner = tieBreakWinner;
                r.decidedBy = "HOST_DECIDES";
                r.tieBreakNote = tieBreakNote.trim();
            } else {
                String detail = switch (format.tieBreak) {
                    case "DECIDER_GAME" -> "The tie is level. Add a decider game.";
                    case "HOST_DECIDES" -> "The tie is level. Pick the winner and write a note.";
                    default -> "The tie is level on goals too. Add a decider game or pick the winner with a note.";
                };
                throw ApiException.unprocessable("TIE_UNRESOLVED", detail, "games");
            }
        }
        if (firstLegForThisHome == null && !"DRAW".equals(r.winner) && !tieWinner.equals(r.winner)) {
            r.winner = tieWinner; // cannot happen for a single leg, kept for safety
        }
        if (firstLegForThisHome == null && "DRAW".equals(r.winner)) r.winner = tieWinner;
        r.winnerEntryId = "HOME".equals(tieWinner) ? homeEntryId : awayEntryId;
        return r;
    }
}
