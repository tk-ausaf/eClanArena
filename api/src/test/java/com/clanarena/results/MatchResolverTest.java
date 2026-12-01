package com.clanarena.results;

import com.clanarena.common.ApiException;
import com.clanarena.tournament.Tournament;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchResolverTest {

    private static Tournament.MatchFormat format(String decideBy, String tieBreak) {
        Tournament.MatchFormat f = new Tournament.MatchFormat();
        f.decideBy = decideBy;
        f.tieBreak = tieBreak;
        return f;
    }

    private static Match.Game g(int order, int h, int a) {
        return new Match.Game(order, "h" + order, "a" + order, h, a, false);
    }

    @Test
    void gamesWonIgnoresDrawnGames() {
        var r = MatchResolver.resolve(format("GAMES_WON", "GOAL_AGGREGATE"), List.of(g(1, 2, 1), g(2, 0, 1), g(3, 3, 3)),
                false, null, null, null, "H", "A");
        assertThat(r.homeScore).isEqualTo(1);
        assertThat(r.awayScore).isEqualTo(1);
        assertThat(r.winner).isEqualTo("DRAW");
        assertThat(r.winnerEntryId).isNull();
    }

    @Test
    void goalAggregateSumsGoals() {
        var r = MatchResolver.resolve(format("GOAL_AGGREGATE", "GOAL_AGGREGATE"), List.of(g(1, 2, 1), g(2, 0, 1), g(3, 3, 1)),
                false, null, null, null, "H", "A");
        assertThat(r.homeScore).isEqualTo(5);
        assertThat(r.awayScore).isEqualTo(3);
        assertThat(r.winnerEntryId).isEqualTo("H");
    }

    @Test
    void knockoutLevelOnGamesFallsBackToGoals() {
        var r = MatchResolver.resolve(format("GAMES_WON", "GOAL_AGGREGATE"), List.of(g(1, 4, 1), g(2, 0, 1), g(3, 2, 2)),
                true, null, null, null, "H", "A");
        assertThat(r.winnerEntryId).isEqualTo("H");
        assertThat(r.decidedBy).isEqualTo("GOAL_AGGREGATE");
    }

    @Test
    void knockoutDeciderGameSettlesTie() {
        Match.Game decider = new Match.Game(4, "h1", "a1", 0, 2, true);
        var r = MatchResolver.resolve(format("GAMES_WON", "DECIDER_GAME"), List.of(g(1, 1, 0), g(2, 0, 1), g(3, 1, 1), decider),
                true, null, null, null, "H", "A");
        assertThat(r.winnerEntryId).isEqualTo("A");
        assertThat(r.decidedBy).isEqualTo("DECIDER_GAME");
    }

    @Test
    void hostDecisionNeedsNote() {
        var games = List.of(g(1, 1, 1));
        var f = format("GAMES_WON", "HOST_DECIDES");
        assertThatThrownBy(() -> MatchResolver.resolve(f, games, true, null, "HOME", " ", "H", "A"))
                .isInstanceOf(ApiException.class).hasMessageContaining("Pick the winner");
        var r = MatchResolver.resolve(f, games, true, null, "AWAY", "Home side no-showed the replay", "H", "A");
        assertThat(r.winnerEntryId).isEqualTo("A");
        assertThat(r.tieBreakNote).isEqualTo("Home side no-showed the replay");
    }

    @Test
    void secondLegAggregatesBothLegs() {
        // leg 1 seen from this match's home side: 0 - 2
        var firstLeg = new MatchResolver.Score(0, 2, 1, 4);
        var r = MatchResolver.resolve(format("GAMES_WON", "GOAL_AGGREGATE"), List.of(g(1, 3, 0), g(2, 2, 0), g(3, 1, 0)),
                true, firstLeg, null, null, "H", "A");
        assertThat(r.homeScore).isEqualTo(3);
        assertThat(r.winnerEntryId).isEqualTo("H");
    }
}
