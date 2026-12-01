/**
 * API contract between the React app and the Spring Boot API.
 * This file is the source of truth: backend DTOs (api/src/main/java/com/clanarena/**/dto) mirror it.
 *
 * Conventions
 *  - Base URL: /api/v1. JSON everywhere. Times are ISO 8601 UTC strings. IDs are 24-char hex.
 *  - Auth: httpOnly cookies `access_token` (15 min) and `refresh_token` (30 days).
 *    On a 401 with code TOKEN_EXPIRED/UNAUTHENTICATED, call POST /auth/refresh once, then retry.
 *  - CSRF: cookie `XSRF-TOKEN` (readable by JS). Send its value in header `X-CSRF-Token` on every
 *    non-GET request. GET /auth/csrf sets the cookie; call it once at app start.
 *  - Idempotency: POSTs that create things accept an `Idempotency-Key` header.
 *  - Pagination: ?page=0&size=20 -> Page<T>.
 *  - Errors: application/problem+json -> Problem.
 *  - Mutable resources (clan, tournament, match) carry `version`; send it back; stale -> 409 VERSION_CONFLICT.
 */

export type ID = string;
export type ISODate = string;

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

export interface Problem {
  type: string;
  title: string;
  status: number;
  code: ErrorCode;
  detail: string;
  fields?: { path: string; code: string; message?: string }[];
}

export type ErrorCode =
  | 'VALIDATION_FAILED' | 'PLAYER_USED_TWICE' | 'PLAYER_NOT_ON_ROSTER' | 'PLAYER_IN_TWO_ENTRIES'
  | 'SLUG_TAKEN' | 'SLUG_RESERVED' | 'USERNAME_TAKEN' | 'EMAIL_TAKEN' | 'ALREADY_MEMBER' | 'REQUEST_PENDING'
  | 'INVALID_STATE' | 'NEXT_ROUND_PLAYED' | 'VERSION_CONFLICT' | 'TIE_UNRESOLVED' | 'EMAIL_NOT_VERIFIED'
  | 'BAD_CREDENTIALS' | 'UNAUTHENTICATED' | 'TOKEN_EXPIRED' | 'FORBIDDEN' | 'NOT_FOUND' | 'RATE_LIMITED'
  | 'ENTRY_FULL' | 'ALREADY_ENTERED' | 'SUBTEAM_IN_USE' | 'CSRF_INVALID';

// ---------- enums ----------
export type Platform = 'MOBILE' | 'PLAYSTATION' | 'XBOX' | 'PC';
export type GlobalRole = 'PLAYER' | 'SUPER_ADMIN';
/** Clan-wide roles stored on membership; CAPTAIN and MEMBER are derived for display. */
export type ClanRole = 'OWNER' | 'ADMIN' | 'HOST' | 'CAPTAIN' | 'MEMBER';
export type ClanStatus = 'ACTIVE' | 'SUSPENDED';
export type JoinPolicy = 'OPEN' | 'INVITE_ONLY';
export type ParticipantType = 'PLAYER' | 'CLAN' | 'SUBTEAM';
export type Structure = 'KNOCKOUT' | 'LEAGUE' | 'GROUPS_THEN_KNOCKOUT';
export type EntryPolicy = 'CLAN_ONLY' | 'OPEN' | 'INVITE_ONLY';
export type DecideBy = 'GAMES_WON' | 'GOAL_AGGREGATE';
export type TieBreak = 'GOAL_AGGREGATE' | 'DECIDER_GAME' | 'HOST_DECIDES';
export type TournamentStatus = 'DRAFT' | 'REGISTRATION' | 'LOCKED' | 'ONGOING' | 'COMPLETED' | 'CANCELLED';
export type EntryStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN' | 'ELIMINATED';
export type MatchStatus = 'SCHEDULED' | 'COMPLETED' | 'WALKOVER' | 'BYE' | 'VOID';
export type Stage = 'LEAGUE' | 'GROUP' | 'KNOCKOUT';
export type Side = 'HOME' | 'AWAY';
/** Open-question decision: results count immediately, the other side can dispute, super admin approves. */
export type ResultApproval = 'PENDING' | 'DISPUTED' | 'APPROVED';

// ---------- shared shapes ----------
export interface Theme {
  primary: string;
  secondary: string;
  onPrimary: string;
  onSecondary: string;
  contrastWarning?: boolean;
}

export interface EloInfo {
  rating: number;
  games: number;
  provisional: boolean;
}

export interface UserLite {
  id: ID;
  username: string;
  displayName: string;
  avatarUrl: string | null;
  elo: number;
  provisional: boolean;
}

export interface ClanLite {
  id: ID;
  slug: string;
  name: string;
  logoUrl: string | null;
  theme: Theme;
}

// ---------- auth & me ----------
/** POST /auth/signup */
export interface SignupRequest { displayName: string; username: string; email: string; password: string }
/** POST /auth/login */
export interface LoginRequest { login: string; password: string; rememberMe: boolean }
/** GET /auth/username-available?u= */
export interface UsernameAvailability { username: string; available: boolean; reason?: 'TAKEN' | 'INVALID' | 'RESERVED' }
/** POST /auth/password-reset {email} -> 202 ; POST /auth/password-reset/confirm {token,password} -> 204 */
export interface PasswordResetConfirm { token: string; password: string }
/** GET /auth/config -> which login methods are enabled */
export interface AuthConfig { googleEnabled: boolean; brandName: string; publicUrl: string }

export interface NotificationPrefs {
  joinRequestDecisions: boolean;
  tournamentInvites: boolean;
  resultsRecorded: boolean;
}

export interface MyMembership {
  clanId: ID;
  clanSlug: string;
  clanName: string;
  logoUrl: string | null;
  theme: Theme;
  roles: ClanRole[]; // includes derived CAPTAIN / MEMBER
  subteamId: ID | null;
  subteamName: string | null;
  joinedAt: ISODate;
}

/** GET /me (401 when logged out), PATCH /me, DELETE /me */
export interface Me {
  id: ID;
  username: string;
  displayName: string;
  email: string | null;
  avatarUrl: string | null;
  efootballId: string | null;
  platform: Platform | null;
  timezone: string;
  globalRole: GlobalRole;
  emailVerified: boolean;
  profileCompleted: boolean;
  hasPassword: boolean;
  googleLinked: boolean;
  elo: EloInfo;
  notificationPrefs: NotificationPrefs;
  primaryClanId: ID | null;
  memberships: MyMembership[];
}

/** PATCH /me (all optional) */
export interface UpdateMeRequest {
  displayName?: string;
  username?: string;
  efootballId?: string | null;
  platform?: Platform | null;
  timezone?: string;
  profileCompleted?: boolean;
}
/** POST /me/avatar (multipart "file") -> Me ; PUT /me/password {currentPassword?, newPassword} -> 204
 *  PUT /me/primary-clan {clanId} -> Me ; POST /auth/google/disconnect -> Me */

/** GET /me/dashboard */
export interface Dashboard {
  stats: { elo: number; provisional: boolean; globalRank: number | null; clans: number; matchesDue: number };
  nextMatch: MyMatch | null;
  clans: MyMembership[];
  openTournaments: TournamentSummary[];
  pendingRequests: { clanSlug: string; requestId: ID }[];
}

export interface MyMatch {
  match: Match;
  tournament: { id: ID; slug: string; name: string; clanSlug: string };
  mySide: Side;
  /** set when the user's game is known from lineups (team matches) */
  myGameOrder: number | null;
  opponentPlayer: UserLite | null;
}

/** GET /me/notifications?unread=true&page=&size= -> Page<Notification> & { unread: number }
 *  POST /me/notifications/read-all ; POST /me/notifications/{id}/read
 *  GET /me/notifications/unread-count -> { unread: number }
 *  GET /me/notifications/stream -> text/event-stream (401 when signed out); events:
 *    "notification" { notification: Notification, unread: number } and "unread" { unread: number } */
export interface Notification {
  id: ID;
  type: NotificationType;
  text: string;
  link: string | null; // app route, e.g. /tuskers/manage/requests
  read: boolean;
  createdAt: ISODate;
}
export type NotificationType =
  | 'JOIN_REQUEST_RECEIVED' | 'JOIN_REQUEST_DECIDED' | 'ROLE_CHANGED' | 'TOURNAMENT_INVITE' | 'ENTRY_DECIDED'
  | 'FIXTURES_PUBLISHED' | 'LINEUP_DUE' | 'LINEUP_SUBMITTED' | 'RESULT_RECORDED' | 'RESULT_EDITED'
  | 'RESULT_DISPUTED' | 'TOURNAMENT_COMPLETED' | 'OWNER_INVITE' | 'ENTRY_RECEIVED'
  | 'DISPUTE_SETTLED' | 'MATCH_VOIDED' | 'MATCH_SCHEDULED' | 'KICKOFF_REMINDER';

// ---------- players ----------
/** GET /players/{username} */
export interface PlayerProfile {
  id: ID;
  username: string;
  displayName: string;
  avatarUrl: string | null;
  platform: Platform | null;
  efootballId: string | null;
  joinedAt: ISODate;
  elo: EloInfo;
  globalRank: number | null;
  record: { played: number; won: number; drawn: number; lost: number };
  clans: { slug: string; name: string; logoUrl: string | null; theme: Theme; roles: ClanRole[]; subteamName: string | null }[];
  titles: Title[];
}
export interface Title {
  tournamentId: ID;
  tournamentName: string;
  tournamentSlug: string;
  clanSlug: string;
  placement: 'WINNER' | 'RUNNER_UP';
  at: ISODate;
}
/** GET /players/{username}/games?page=&size= -> Page<PlayerGame> */
export interface PlayerGame {
  matchId: ID;
  tournamentId: ID;
  tournamentName: string;
  tournamentSlug: string;
  clanSlug: string;
  roundLabel: string; // "R1", "QF", "F", "Group A R2"
  playedAt: ISODate;
  opponent: { username: string; displayName: string; clanName: string | null };
  goalsFor: number;
  goalsAgainst: number;
  outcome: 'W' | 'D' | 'L';
  eloDelta: number | null;
}
/** GET /players/{username}/rating-history -> RatingPoint[] (first point is the 1200 start) */
export interface RatingPoint { at: ISODate; rating: number }
/** GET /players/search?q= -> UserLite[] (max 10; used by pickers) */

// ---------- clans ----------
export interface ClanSummary extends ClanLite {
  bio: string | null;
  memberCount: number;
  elo: number;
  clanMatches: number;
  titles: number;
  joinPolicy: JoinPolicy;
  status: ClanStatus;
  /** for logged-in callers */
  myRelation?: 'MEMBER' | 'PENDING' | 'NONE';
  myRequestId?: ID | null;
}
/** GET /clans?q=&sort=elo|members|name|new&accepting=true&page=&size= -> Page<ClanSummary> */

/** GET /clans/{slug} */
export interface ClanDetail extends ClanSummary {
  timezone: string;
  owner: UserLite | null;
  ownerInvitePending: boolean;
  createdAt: ISODate;
  version: number;
  myRoles: ClanRole[]; // empty when not a member
  canManage: boolean; // owner/admin/super admin
  canHost: boolean; // owner/admin/host/super admin
}
/** PATCH /clans/{slug} */
export interface UpdateClanRequest {
  name?: string;
  bio?: string | null;
  timezone?: string;
  joinPolicy?: JoinPolicy;
  theme?: { primary: string; secondary: string };
  version: number;
}
/** POST /clans/{slug}/logo (multipart "file") -> ClanDetail */

/** GET /clans/{slug}/members?q=&subteam=&page=&size= -> Page<Member> */
export interface Member {
  userId: ID;
  username: string;
  displayName: string;
  avatarUrl: string | null;
  roles: ClanRole[];
  subteam: { id: ID; name: string; slug: string } | null;
  elo: number;
  games: number;
  provisional: boolean;
  joinedAt: ISODate;
}
/** PUT /clans/{slug}/members/{userId}/roles  { roles: ('ADMIN'|'HOST')[] } -> Member
 *  PUT /clans/{slug}/members/{userId}/subteam { subteamId: ID|null } -> Member
 *  DELETE /clans/{slug}/members/{userId} (remove, or leave if self) -> 204
 *  POST /clans/{slug}/transfer-ownership { userId } -> ClanDetail
 *  POST /clans/{slug}/members { username } (admin adds a member directly) -> Member */

/** POST /clans/{slug}/join-requests { message? } -> JoinRequest (201)
 *  GET /clans/{slug}/join-requests?status=PENDING -> JoinRequest[]
 *  POST /clans/{slug}/join-requests/{id}/decision { decision: 'APPROVE'|'DECLINE', subteamId?: ID } -> JoinRequest
 *  DELETE /clans/{slug}/join-requests/{id} -> 204 (withdraw own) */
export interface JoinRequest {
  id: ID;
  clanSlug: string;
  user: UserLite & { otherClans: { slug: string; name: string }[] };
  message: string | null;
  status: 'PENDING' | 'APPROVED' | 'DECLINED' | 'WITHDRAWN';
  membershipId?: ID | null;
  createdAt: ISODate;
  decidedAt: ISODate | null;
}

/** GET /clans/{slug}/subteams -> Subteam[] ; POST { name, captainIds?: ID[], memberIds?: ID[] } -> Subteam
 *  GET /clans/{slug}/subteams/{team} -> SubteamDetail
 *  PATCH /clans/{slug}/subteams/{team} { name?, captainIds? } -> SubteamDetail
 *  PUT /clans/{slug}/subteams/{team}/members { memberIds: ID[] } -> SubteamDetail  (moves players from other subteams)
 *  DELETE /clans/{slug}/subteams/{team} -> 204 (409 SUBTEAM_IN_USE when in an ongoing tournament) */
export interface Subteam {
  id: ID;
  clanId: ID;
  name: string;
  slug: string;
  captains: UserLite[];
  memberCount: number;
  avgElo: number | null;
}
export interface SubteamDetail extends Subteam {
  members: Member[];
  record: { played: number; won: number; drawn: number; lost: number };
  tournaments: { id: ID; slug: string; name: string; clanSlug: string; status: TournamentStatus; standing: string }[];
  canManageRoster: boolean;
}

/** GET /clans/{slug}/leaderboards?type=players|titles|subteams&top= */
export interface ClanPlayerRow {
  rank: number | null; // null when provisional
  user: UserLite;
  subteamName: string | null;
  games: number;
  globalRank: number | null;
}
export interface ClanTitleRow { user: UserLite; titles: number; runnerUps: number }
export interface ClanSubteamRow { subteamId: ID; name: string; slug: string; played: number; won: number; drawn: number; lost: number; goalDiff: number; points: number }
export type ClanLeaderboard =
  | { type: 'players'; rows: ClanPlayerRow[] }
  | { type: 'titles'; rows: ClanTitleRow[] }
  | { type: 'subteams'; rows: ClanSubteamRow[] };

/** GET /clans/{slug}/results?limit=5 -> RecentResult[] */
export interface RecentResult {
  matchId: ID;
  tournamentId: ID;
  tournamentName: string;
  tournamentSlug: string;
  clanSlug: string;
  roundLabel: string;
  home: string;
  away: string;
  homeScore: number;
  awayScore: number;
  recordedAt: ISODate;
}

// ---------- tournaments ----------
export interface MatchFormat {
  starters: number; // 1..5 (1 for PLAYER)
  subs: number; // 0..3 (0 for PLAYER)
  games: number; // = starters
  decideBy: DecideBy;
  tieBreak: TieBreak;
  legs: 1 | 2;
}
export interface PointsConfig { win: number; draw: number; loss: number }
export interface GroupsConfig { count: number; advancePerGroup: number }

export interface TournamentSummary {
  id: ID;
  slug: string;
  name: string;
  hostClan: ClanLite;
  participantType: ParticipantType;
  structure: Structure;
  entryPolicy: EntryPolicy;
  matchFormat: MatchFormat;
  rated: boolean;
  status: TournamentStatus;
  entriesCount: number;
  maxEntries: number;
  currentRound: number | null;
  totalRounds: number | null;
  registrationClosesAt: ISODate | null;
  startsAt: ISODate | null;
  /** for logged-in callers: whether "Enter" should show */
  canEnter?: boolean;
  version: number;
}

/** GET /tournaments/{id}  (id may also be "{clanSlug}/{tournamentSlug}" via GET /clans/{slug}/tournaments/{tslug}) */
export interface Tournament extends TournamentSummary {
  description: string | null;
  invited: { type: ParticipantType; refId: ID; name: string }[];
  points: PointsConfig;
  groups: GroupsConfig | null;
  walkoverScore: { home: number; away: number };
  roundIntervalDays: number;
  hosts: UserLite[];
  winner: { entryId: ID; displayName: string } | null;
  runnerUp: { entryId: ID; displayName: string } | null;
  canManage: boolean; // host of this tournament, clan owner/admin, super admin
  canSetRated: boolean; // clan owner or super admin
  myEntry: Entry | null;
  createdAt: ISODate;
  doubleRoundRobin: boolean;
}

// ---------- directory (cross-clan search for invite pickers; signed in) ----------
/** GET /directory/players?q=&page=&size= -> Page<UserLite>  (size max 50)
 *  GET /directory/clans?q=&page=&size= -> Page<DirectoryClan>
 *  GET /directory/subteams?q=&page=&size= -> Page<DirectorySubteam> (matches subteam or clan name) */
export interface DirectoryClan { id: ID; slug: string; name: string; logoUrl: string | null; memberCount: number }
export interface DirectorySubteam {
  id: ID;
  slug: string;
  name: string;
  clanId: ID;
  clanSlug: string | null;
  clanName: string | null;
  clanLogoUrl: string | null;
}

/** GET /clans/{slug}/tournaments?status=ONGOING,REGISTRATION|active|... -> TournamentSummary[] (drafts only for hosts)
 *  GET /clans/{slug}/tournaments/{tslug} -> Tournament
 *  POST /clans/{slug}/tournaments CreateTournamentRequest -> { id, status, url, version } (201)
 *  PATCH /tournaments/{id} Partial<CreateTournamentRequest> & { version } -> Tournament (DRAFT/REGISTRATION only)
 *  POST /tournaments/{id}/publish { version } -> Tournament
 *  POST /tournaments/{id}/cancel { version } -> Tournament */
export interface CreateTournamentRequest {
  name: string;
  slug?: string;
  description?: string | null;
  participantType: ParticipantType;
  structure: Structure;
  entryPolicy: EntryPolicy;
  invited?: { type: ParticipantType; refId: ID }[];
  maxEntries: number;
  matchFormat: { starters: number; subs: number; decideBy: DecideBy; tieBreak: TieBreak; legs: 1 | 2 };
  points: PointsConfig;
  groups?: GroupsConfig | null;
  doubleRoundRobin?: boolean;
  rated: boolean;
  coHostIds?: ID[];
  registrationClosesAt?: ISODate | null;
  startsAt?: ISODate | null;
  roundIntervalDays?: number; // default 7
}

/** GET /tournaments/{id}/entries -> Entry[]
 *  POST /tournaments/{id}/entries { type, refId, roster?: ID[] } -> Entry (201). For PLAYER, refId = own user id.
 *  POST /tournaments/{id}/entries/{entryId}/decision { decision: 'ACCEPT'|'REJECT' } -> Entry
 *  PUT /tournaments/{id}/entries/{entryId}/roster { roster: ID[] } -> Entry
 *  POST /tournaments/{id}/entries/{entryId}/unlock-roster -> Entry (host, while locked/ongoing)
 *  DELETE /tournaments/{id}/entries/{entryId} -> 204 (withdraw, before lock)
 *  GET /tournaments/{id}/entry-options -> EntryOption[] (what the caller may enter: self, clans, subteams)
 *  GET /tournaments/{id}/roster-warnings -> RosterWarning[]
 *  PUT /tournaments/{id}/seeds { seeds: { entryId: ID; seed: number }[] } -> Entry[]
 *  POST /tournaments/{id}/lock { version, dryRun } -> LockResult */
export interface Entry {
  id: ID;
  tournamentId: ID;
  type: ParticipantType;
  refId: ID;
  displayName: string;
  logoUrl: string | null;
  clanSlug: string | null;
  roster: UserLite[];
  rosterLocked: boolean;
  seed: number | null;
  groupId: string | null;
  status: EntryStatus;
  canManage: boolean;
  /** roster candidates for the entry manager: members of the clan / subteam */
  rosterCandidates?: UserLite[];
}
export interface EntryOption { type: ParticipantType; refId: ID; name: string; logoUrl: string | null; alreadyEntered: boolean }
export interface RosterWarning { userId: ID; displayName: string; entries: { entryId: ID; displayName: string }[]; message: string }

export interface LockResult {
  status: TournamentStatus;
  rounds: number;
  matchesCreated: number;
  firstRound: { matchId: ID | null; home: string; away: string; deadline: ISODate | null }[];
  dryRun: boolean;
}

export interface EntryRef {
  entryId: ID;
  displayName: string;
  logoUrl: string | null;
  type: ParticipantType;
  refId: ID;
}

export interface Lineup {
  starters: UserLite[];
  subs: UserLite[];
  submittedAt: ISODate;
}

export interface Game {
  order: number;
  homePlayer: UserLite | null;
  awayPlayer: UserLite | null;
  homeGoals: number;
  awayGoals: number;
  decider: boolean;
}

export interface MatchResult {
  homeScore: number;
  awayScore: number;
  winner: Side | 'DRAW' | null;
  winnerEntryId: ID | null;
  decidedBy: string; // GAMES_WON | GOAL_AGGREGATE | DECIDER_GAME | HOST_DECIDES | WALKOVER | BYE | VOID
  tieBreakNote: string | null;
  homeGoals: number;
  awayGoals: number;
}

/** GET /matches/{id} */
export interface Match {
  id: ID;
  tournamentId: ID;
  stage: Stage;
  round: number;
  roundLabel: string;
  groupId: string | null;
  bracketSlot: string | null;
  leg: number;
  home: EntryRef | null;
  away: EntryRef | null;
  deadline: ISODate | null;
  status: MatchStatus;
  /** opponent lineup is null until both are submitted or deadline passed (unless caller is a host) */
  lineups: { home: Lineup | null; away: Lineup | null; homeSubmitted: boolean; awaySubmitted: boolean };
  games: Game[];
  result: MatchResult | null;
  /** results count for standings, Elo and progress only once APPROVED by the super admin */
  approval: ResultApproval | null;
  dispute: MatchDispute | null;
  recordedAt: ISODate | null;
  version: number;
  /** agreed kick-off time (separate from the deadline) */
  scheduledAt: ISODate | null;
  /** set when status is VOID; a voided knockout tie carries a result with decidedBy VOID naming who went through */
  voided: { by: UserLite | null; reason: string; at: ISODate } | null;
  permissions: {
    canRecord: boolean;
    canEdit: boolean;
    canLineupHome: boolean;
    canLineupAway: boolean;
    canDispute: boolean;
    canApprove: boolean;
    /** host: keep a DISPUTED result (POST /settle) or correct it (PUT /result with editReason) */
    canSettle: boolean;
    canVoid: boolean;
    canSchedule: boolean;
  };
  /** roster players per side, for lineup and result pickers (only when caller can use them) */
  rosters?: { home: UserLite[]; away: UserLite[] };
}
export interface MatchDispute {
  by: UserLite;
  reason: string;
  at: ISODate;
  settledBy: UserLite | null;
  settledAt: ISODate | null;
  settlement: 'KEPT' | 'CORRECTED' | null;
  settlementNote: string | null;
}

/** PUT /matches/{id}/lineup */
export interface LineupRequest { side: Side; starters: ID[]; subs: ID[] }
export interface LineupResponse { side: Side; submittedAt: ISODate; opponentSubmitted: boolean }

/** PUT /matches/{id}/result */
export interface ResultRequest {
  version: number;
  games: { order: number; homePlayerId: ID; awayPlayerId: ID; homeGoals: number; awayGoals: number; decider?: boolean }[];
  tieBreakWinner?: Side | null;
  tieBreakNote?: string | null;
  editReason?: string | null;
  override?: boolean; // owner / super admin: allow edit after next round played
}
export interface ResultResponse {
  matchId: ID;
  status: MatchStatus;
  result: MatchResult;
  ratingChanges: { userId: ID; displayName: string; before: number; after: number }[];
  clanRatingChanges: { clanSlug: string; before: number; after: number }[];
  version: number;
}
/** POST /matches/{id}/walkover { winner: Side, version, note? } -> ResultResponse
 *  POST /matches/{id}/dispute { reason } -> Match (the other side, PENDING results only, once)
 *  POST /matches/{id}/settle SettleRequest -> Match (host; DISPUTED -> PENDING, result kept)
 *  POST /matches/{id}/approve { version? } -> Match (super admin; PENDING only)
 *  POST /matches/{id}/void VoidRequest -> Match (host or super admin, ongoing tournaments)
 *  PUT /matches/{id}/schedule ScheduleRequest -> Match (either side's captains/admins or the host)
 *  POST /tournaments/{id}/entries/{entryId}/retire { reason } -> 204 (host; voids the entry's open matches) */
export interface SettleRequest { version: number; note: string }
export interface VoidRequest { version: number; reason: string; advance?: Side | null }
export interface ScheduleRequest { version: number; scheduledAt: ISODate | null }

export interface StandingRow {
  rank: number;
  entryId: ID;
  displayName: string;
  logoUrl: string | null;
  played: number;
  won: number;
  drawn: number;
  lost: number;
  gamesFor: number;
  gamesAgainst: number;
  goalsFor: number;
  goalsAgainst: number;
  points: number;
  form: ('W' | 'D' | 'L')[];
}
export interface StandingsTable { groupId: string | null; rows: StandingRow[] }

export interface RoundBlock {
  stage: Stage;
  round: number;
  groupId: string | null;
  label: string; // "Round 2", "Group A - Round 1", "Quarter-finals", "Final"
  matches: Match[];
}

/** GET /tournaments/{id}/overview */
export interface TournamentOverview {
  tournament: Tournament;
  standings: StandingsTable[];
  rounds: RoundBlock[];
  myMatch: MyMatch | null;
  entries: Entry[];
}

/** GET /tournaments/{id}/bracket */
export interface Bracket {
  rounds: {
    round: number;
    label: string;
    ties: {
      slot: string;
      home: { entryId: ID; displayName: string; score: number | null; bye: boolean } | null;
      away: { entryId: ID; displayName: string; score: number | null; bye: boolean } | null;
      winnerEntryId: ID | null;
      matchIds: ID[];
    }[];
  }[];
}

/** GET /tournaments/{id}/standings -> StandingsTable[] */

/** GET /tournaments/{id}/export?type=fixtures|results|standings&round= */
export interface ExportText { type: 'fixtures' | 'results' | 'standings'; round: number | null; text: string; url: string }

/** GET /tournaments/{id}/admin -> TournamentAdminView (hosts) */
export interface TournamentAdminView {
  tournament: Tournament;
  entries: Entry[];
  warnings: RosterWarning[];
  overdue: Match[];
}

// ---------- global leaderboards ----------
/** GET /leaderboards/players?platform=&clan=&page=&size= */
export interface PlayerLeaderboardRow {
  rank: number;
  user: UserLite;
  clan: { slug: string; name: string; primary: string } | null;
  extraClans: number;
  platform: Platform | null;
  games: number;
  elo: number;
}
export interface PlayerLeaderboard extends Page<PlayerLeaderboardRow> {
  me: { rank: number | null; elo: number; page: number | null } | null;
}
/** GET /leaderboards/clans?page=&size= */
export interface ClanLeaderboardRow {
  rank: number;
  clan: ClanLite;
  members: number;
  matches: number;
  elo: number;
}

// ---------- super admin ----------
/** GET /admin/clans?q=&page= -> Page<AdminClan>
 *  POST /admin/clans RegisterClanRequest -> RegisterClanResponse (201)
 *  PATCH /admin/clans/{id} { name?, slug?, bio?, theme?, timezone? } -> AdminClan
 *  PATCH /admin/clans/{id}/status { status: ClanStatus } -> AdminClan
 *  POST /admin/clans/{id}/transfer-owner { username } -> AdminClan
 *  GET /admin/clans/slug-available?slug= -> { slug, available, reason? }
 *  GET /admin/results?approval=PENDING|DISPUTED|APPROVED&page= -> Page<AdminResultRow> (default PENDING, oldest first)
 *  POST /admin/ratings/recompute -> 202 (full Elo recompute runs in the background)
 *  GET /admin/audit?action=&clanId=&from=&to=&page= -> Page<AuditEntry> */
export interface AdminClan {
  id: ID;
  slug: string;
  name: string;
  theme: Theme;
  owner: UserLite | null;
  ownerInvitePending: boolean;
  memberCount: number;
  status: ClanStatus;
  createdAt: ISODate;
}
export interface RegisterClanRequest {
  name: string;
  slug: string;
  ownerUsername?: string | null;
  ownerInvite?: boolean;
  ownerInviteEmail?: string | null;
  theme: { primary: string; secondary: string };
  timezone: string;
  bio?: string | null;
}
export interface RegisterClanResponse {
  id: ID;
  slug: string;
  name: string;
  url: string;
  owner: { userId: ID; username: string } | null;
  ownerInviteUrl?: string | null;
  theme: Theme;
  status: ClanStatus;
  createdAt: ISODate;
}
/** POST /admin/clans/{id}/logo (multipart "file") -> AdminClan */
export interface AdminResultRow {
  match: Match;
  tournament: { id: ID; slug: string; name: string; clanSlug: string };
}
export interface AuditEntry {
  id: ID;
  actor: UserLite | null;
  action: string;
  targetType: string;
  targetId: ID;
  targetLabel: string | null;
  clanId: ID | null;
  before: unknown;
  after: unknown;
  note: string | null;
  at: ISODate;
}

// ---------- owner invites ----------
/** GET /invites/{token} -> { clanSlug, clanName, expiresAt } ; POST /invites/{token}/claim -> ClanDetail */
export interface OwnerInviteInfo { clanSlug: string; clanName: string; expiresAt: ISODate }
