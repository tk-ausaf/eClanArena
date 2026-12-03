package com.eclanarena.common;

import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.User;

import java.time.Instant;
import java.util.List;

/**
 * Response shapes. They mirror web/src/api/types.ts field for field; TypeScript interfaces that extend
 * others are flattened here.
 */
public final class Dto {
    private Dto() {}

    // ---------- shared ----------
    public record ThemeDto(String primary, String secondary, String onPrimary, String onSecondary, Boolean contrastWarning) {}

    public record EloInfo(int rating, int games, boolean provisional) {}

    public record UserLite(String id, String username, String displayName, String avatarUrl, int elo, boolean provisional) {}

    public record ClanLite(String id, String slug, String name, String logoUrl, ThemeDto theme) {}

    // ---------- me ----------
    public record MyMembership(String clanId, String clanSlug, String clanName, String logoUrl, ThemeDto theme,
                               List<String> roles, String subteamId, String subteamName, Instant joinedAt) {}

    public record Me(String id, String username, String displayName, String email, String avatarUrl, String efootballId,
                     String platform, String timezone, String globalRole, boolean emailVerified, boolean profileCompleted,
                     boolean hasPassword, boolean googleLinked, EloInfo elo, User.NotificationPrefs notificationPrefs,
                     String primaryClanId, List<MyMembership> memberships) {}

    public record DashboardStats(int elo, boolean provisional, Integer globalRank, int clans, int matchesDue) {}

    public record PendingRequest(String clanSlug, String requestId) {}

    public record Dashboard(DashboardStats stats, MyMatch nextMatch, List<MyMembership> clans,
                            List<TournamentSummary> openTournaments, List<PendingRequest> pendingRequests) {}

    public record TournamentRef(String id, String slug, String name, String clanSlug) {}

    public record MyMatch(MatchDto match, TournamentRef tournament, String mySide, Integer myGameOrder, UserLite opponentPlayer) {}

    public record NotificationDto(String id, String type, String text, String link, boolean read, Instant createdAt) {}

    public record NotificationPage(List<NotificationDto> items, int page, int size, long total, long unread) {}

    // ---------- players ----------
    public record PlayerRecord(int played, int won, int drawn, int lost) {}

    public record PlayerClan(String slug, String name, String logoUrl, ThemeDto theme, List<String> roles, String subteamName) {}

    public record TitleDto(String tournamentId, String tournamentName, String tournamentSlug, String clanSlug,
                           String placement, Instant at) {}

    public record PlayerProfile(String id, String username, String displayName, String avatarUrl, String platform,
                                String efootballId, Instant joinedAt, EloInfo elo, Integer globalRank, PlayerRecord record,
                                List<PlayerClan> clans, List<TitleDto> titles) {}

    public record Opponent(String username, String displayName, String clanName) {}

    public record PlayerGame(String matchId, String tournamentId, String tournamentName, String tournamentSlug,
                             String clanSlug, String roundLabel, Instant playedAt, Opponent opponent, int goalsFor,
                             int goalsAgainst, String outcome, Double eloDelta) {}

    public record RatingPoint(Instant at, double rating) {}

    // ---------- clans ----------
    public record ClanSummary(String id, String slug, String name, String logoUrl, ThemeDto theme, String bio,
                              int memberCount, int elo, int clanMatches, int titles, String joinPolicy, String status,
                              String myRelation, String myRequestId) {}

    public record ClanDetail(String id, String slug, String name, String logoUrl, ThemeDto theme, String bio,
                             int memberCount, int elo, int clanMatches, int titles, String joinPolicy, String status,
                             String myRelation, String myRequestId, String timezone, UserLite owner,
                             boolean ownerInvitePending, Instant createdAt, long version, List<String> myRoles,
                             boolean canManage, boolean canHost) {}

    public record SubteamRef(String id, String name, String slug) {}

    public record Member(String userId, String username, String displayName, String avatarUrl, List<String> roles,
                         SubteamRef subteam, int elo, int games, boolean provisional, Instant joinedAt) {}

    public record ClanRef(String slug, String name) {}

    public record JoinUser(String id, String username, String displayName, String avatarUrl, int elo, boolean provisional,
                           List<ClanRef> otherClans) {}

    public record JoinRequestDto(String id, String clanSlug, JoinUser user, String message, String status,
                                 String membershipId, Instant createdAt, Instant decidedAt) {}

    public record SubteamDto(String id, String clanId, String name, String slug, List<UserLite> captains,
                             int memberCount, Integer avgElo) {}

    public record SubteamTournament(String id, String slug, String name, String clanSlug, String status, String standing) {}

    public record SubteamDetail(String id, String clanId, String name, String slug, List<UserLite> captains,
                                int memberCount, Integer avgElo, List<Member> members, PlayerRecord record,
                                List<SubteamTournament> tournaments, boolean canManageRoster) {}

    public record ClanPlayerRow(Integer rank, UserLite user, String subteamName, int games, Integer globalRank) {}

    public record ClanTitleRow(UserLite user, int titles, int runnerUps) {}

    public record ClanSubteamRow(String subteamId, String name, String slug, int played, int won, int drawn, int lost,
                                 int goalDiff, int points) {}

    public record ClanLeaderboard(String type, List<?> rows) {}

    public record RecentResult(String matchId, String tournamentId, String tournamentName, String tournamentSlug,
                               String clanSlug, String roundLabel, String home, String away, int homeScore,
                               int awayScore, Instant recordedAt) {}

    // ---------- tournaments ----------
    public record TournamentSummary(String id, String slug, String name, ClanLite hostClan, String participantType,
                                    String structure, String entryPolicy, Tournament.MatchFormat matchFormat,
                                    boolean rated, String status, long entriesCount, int maxEntries,
                                    Integer currentRound, Integer totalRounds, Instant registrationClosesAt,
                                    Instant startsAt, Boolean canEnter, long version) {}

    public record InvitedDto(String type, String refId, String name) {}

    public record EntryName(String entryId, String displayName) {}

    public record TournamentDto(String id, String slug, String name, ClanLite hostClan, String participantType,
                                String structure, String entryPolicy, Tournament.MatchFormat matchFormat,
                                boolean rated, String status, long entriesCount, int maxEntries,
                                Integer currentRound, Integer totalRounds, Instant registrationClosesAt,
                                Instant startsAt, Boolean canEnter, long version, String description,
                                List<InvitedDto> invited, Tournament.Points points, Tournament.Groups groups,
                                Tournament.Score walkoverScore, int roundIntervalDays, List<UserLite> hosts,
                                EntryName winner, EntryName runnerUp, boolean canManage, boolean canSetRated,
                                EntryDto myEntry, Instant createdAt, boolean doubleRoundRobin) {}

    public record CreatedTournament(String id, String status, String url, long version) {}

    public record EntryDto(String id, String tournamentId, String type, String refId, String displayName,
                           String logoUrl, String clanSlug, List<UserLite> roster, boolean rosterLocked, Integer seed,
                           String groupId, String status, boolean canManage, List<UserLite> rosterCandidates) {}

    public record EntryOption(String type, String refId, String name, String logoUrl, boolean alreadyEntered) {}

    public record RosterWarning(String userId, String displayName, List<EntryName> entries, String message) {}

    public record FirstRoundRow(String matchId, String home, String away, Instant deadline) {}

    public record LockResult(String status, int rounds, int matchesCreated, List<FirstRoundRow> firstRound, boolean dryRun) {}

    public record EntryRef(String entryId, String displayName, String logoUrl, String type, String refId) {}

    public record LineupDto(List<UserLite> starters, List<UserLite> subs, Instant submittedAt) {}

    public record LineupsDto(LineupDto home, LineupDto away, boolean homeSubmitted, boolean awaySubmitted) {}

    public record GameDto(int order, UserLite homePlayer, UserLite awayPlayer, int homeGoals, int awayGoals, boolean decider) {}

    public record MatchResultDto(int homeScore, int awayScore, String winner, String winnerEntryId, String decidedBy,
                                 String tieBreakNote, int homeGoals, int awayGoals) {}

    public record DisputeDto(UserLite by, String reason, Instant at, UserLite settledBy, Instant settledAt,
                             String settlement, String settlementNote) {}

    public record VoidDto(UserLite by, String reason, Instant at) {}

    public record MatchPermissions(boolean canRecord, boolean canEdit, boolean canLineupHome, boolean canLineupAway,
                                   boolean canDispute, boolean canApprove, boolean canSettle, boolean canVoid,
                                   boolean canSchedule) {}

    public record Rosters(List<UserLite> home, List<UserLite> away) {}

    public record MatchDto(String id, String tournamentId, String stage, int round, String roundLabel, String groupId,
                           String bracketSlot, int leg, EntryRef home, EntryRef away, Instant deadline, String status,
                           LineupsDto lineups, List<GameDto> games, MatchResultDto result, String approval,
                           DisputeDto dispute, Instant recordedAt, long version, MatchPermissions permissions,
                           Rosters rosters, Instant scheduledAt, VoidDto voided) {}

    public record LineupResponse(String side, Instant submittedAt, boolean opponentSubmitted) {}

    public record RatingChange(String userId, String displayName, double before, double after) {}

    public record ClanRatingChange(String clanSlug, double before, double after) {}

    public record ResultResponse(String matchId, String status, MatchResultDto result, List<RatingChange> ratingChanges,
                                 List<ClanRatingChange> clanRatingChanges, long version) {}

    public record StandingRowDto(int rank, String entryId, String displayName, String logoUrl, int played, int won,
                                 int drawn, int lost, int gamesFor, int gamesAgainst, int goalsFor, int goalsAgainst,
                                 int points, List<String> form) {}

    public record StandingsTable(String groupId, List<StandingRowDto> rows) {}

    public record RoundBlock(String stage, int round, String groupId, String label, List<MatchDto> matches) {}

    public record Overview(TournamentDto tournament, List<StandingsTable> standings, List<RoundBlock> rounds,
                           MyMatch myMatch, List<EntryDto> entries) {}

    public record BracketSide(String entryId, String displayName, Integer score, boolean bye) {}

    public record BracketTie(String slot, BracketSide home, BracketSide away, String winnerEntryId, List<String> matchIds) {}

    public record BracketRound(int round, String label, List<BracketTie> ties) {}

    public record BracketDto(List<BracketRound> rounds) {}

    public record ExportText(String type, Integer round, String text, String url) {}

    public record TournamentAdminView(TournamentDto tournament, List<EntryDto> entries, List<RosterWarning> warnings,
                                      List<MatchDto> overdue) {}

    // ---------- leaderboards ----------
    public record LbClan(String slug, String name, String primary) {}

    public record PlayerLeaderboardRow(int rank, UserLite user, LbClan clan, int extraClans, String platform, int games, int elo) {}

    public record MeRank(Integer rank, int elo, Integer page) {}

    public record PlayerLeaderboard(List<PlayerLeaderboardRow> items, int page, int size, long total, MeRank me) {}

    public record ClanLeaderboardRow(int rank, ClanLite clan, int members, int matches, int elo) {}

    // ---------- admin ----------
    public record AdminClan(String id, String slug, String name, ThemeDto theme, UserLite owner, boolean ownerInvitePending,
                            int memberCount, String status, Instant createdAt) {}

    public record OwnerRef(String userId, String username) {}

    public record RegisterClanResponse(String id, String slug, String name, String url, OwnerRef owner,
                                       String ownerInviteUrl, ThemeDto theme, String status, Instant createdAt) {}

    public record AdminResultRow(MatchDto match, TournamentRef tournament) {}

    public record AuditEntry(String id, UserLite actor, String action, String targetType, String targetId,
                             String targetLabel, String clanId, Object before, Object after, String note, Instant at) {}

    public record OwnerInviteInfo(String clanSlug, String clanName, Instant expiresAt) {}

    public record SlugAvailability(String slug, boolean available, String reason) {}
}
