package com.eclanarena.results;

import java.time.Instant;

/**
 * Published whenever a match gets or changes a result. Bracket advancement and notifications listen to it.
 * Standings, ratings, tournament progress and leaderboards count approved results only and listen to
 * {@link MatchResultFinalized} instead.
 *
 * @param edit        true when an existing result changed (Elo replays from {@code replayFrom})
 * @param replayFrom  earliest playedAt affected
 * @param notify      false for silent recomputes (byes, cascades)
 */
public record MatchResultRecorded(String tournamentId, String matchId, boolean edit, Instant replayFrom,
                                  boolean sendNotifications) {}
