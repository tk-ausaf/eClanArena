package com.eclanarena.results;

/**
 * Published when a match's result starts or stops counting: the super admin approved it, an approved result was
 * changed or reopened, or the match was voided. Standings, Elo, tournament progress and leaderboard caches listen
 * to this event; bracket advancement and notifications keep listening to {@link MatchResultRecorded}.
 *
 * @param tournamentId the match's tournament
 * @param matchId      the match
 * @param playedAt     when the match was played, so Elo can replay from that point (null if never played)
 */
public record MatchResultFinalized(String tournamentId, String matchId, java.time.Instant playedAt) {
}
