package com.clanarena.results;

import java.time.Instant;

/**
 * Published whenever a match gets, changes or loses a result. Bracket advancement, standings, ratings,
 * tournament progress, leaderboards and notifications listen to it; the results code never calls them.
 *
 * @param edit        true when an existing result changed (Elo replays from {@code replayFrom})
 * @param replayFrom  earliest playedAt affected
 * @param notify      false for silent recomputes (byes, cascades)
 */
public record MatchResultRecorded(String tournamentId, String matchId, boolean edit, Instant replayFrom, boolean notify) {}
