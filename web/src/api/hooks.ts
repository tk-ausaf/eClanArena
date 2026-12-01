import { keepPreviousData, useMutation, useQuery, useQueryClient, type QueryKey } from '@tanstack/react-query';
import { api, upload, type QueryValue } from './client';
import type {
  AdminClan, AdminResultRow, AuditEntry, AuthConfig, Bracket, ClanDetail, ClanLeaderboard, ClanLeaderboardRow,
  ClanStatus, ClanSummary, CreateTournamentRequest, Dashboard, Entry, EntryOption, ExportText, ID, JoinRequest,
  LineupRequest, LineupResponse, LockResult, LoginRequest, Match, Me, Member, Notification, NotificationPrefs,
  OwnerInviteInfo, Page, ParticipantType, PasswordResetConfirm, PlayerGame, PlayerLeaderboard, PlayerProfile,
  RatingPoint, RecentResult, RegisterClanRequest, RegisterClanResponse, ResultRequest, ResultResponse, RosterWarning,
  Side, SignupRequest, StandingsTable, Subteam, SubteamDetail, Tournament, TournamentAdminView, TournamentOverview,
  TournamentSummary, UpdateClanRequest, UpdateMeRequest, UserLite, UsernameAvailability,
} from './types';

// ---------- helpers ----------

/**
 * Mutation that invalidates queries afterwards. By default every cached query is invalidated
 * (only active ones refetch), which keeps all pages consistent after any write.
 */
function useApiMutation<TVars = void, TRes = unknown>(fn: (vars: TVars) => Promise<TRes>, invalidate?: QueryKey[]) {
  const qc = useQueryClient();
  return useMutation<TRes, Error, TVars>({
    mutationFn: fn,
    onSuccess: async () => {
      if (invalidate) await Promise.all(invalidate.map((k) => qc.invalidateQueries({ queryKey: k })));
      else await qc.invalidateQueries();
    },
  });
}

const enc = encodeURIComponent;

// ---------- auth ----------

export const useAuthConfig = () =>
  useQuery({ queryKey: ['auth-config'], queryFn: () => api<AuthConfig>('/auth/config'), staleTime: Infinity });

export const useUsernameAvailable = (u: string) =>
  useQuery({
    queryKey: ['username-available', u],
    queryFn: () => api<UsernameAvailability>('/auth/username-available', { query: { u } }),
    enabled: u.length >= 3,
    staleTime: 30_000,
  });

export const useSignup = () =>
  useApiMutation((body: SignupRequest) => api<Me>('/auth/signup', { method: 'POST', body, idempotent: true }));

export const useLogin = () => useApiMutation((body: LoginRequest) => api<Me>('/auth/login', { method: 'POST', body }));

export const useLogout = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api<void>('/auth/logout', { method: 'POST', noRefresh: true }),
    onSettled: () => {
      qc.setQueryData(['me'], null);
      qc.clear();
    },
  });
};

export const usePasswordResetRequest = () =>
  useMutation({ mutationFn: (email: string) => api<void>('/auth/password-reset', { method: 'POST', body: { email } }) });

export const usePasswordResetConfirm = () =>
  useMutation({ mutationFn: (body: PasswordResetConfirm) => api<void>('/auth/password-reset/confirm', { method: 'POST', body }) });

export const useResendVerification = () =>
  useMutation({ mutationFn: () => api<void>('/auth/verify-email/resend', { method: 'POST' }) });

// ---------- me ----------

export const useUpdateMe = () => useApiMutation((body: UpdateMeRequest) => api<Me>('/me', { method: 'PATCH', body }));
export const useUploadAvatar = () => useApiMutation((file: File) => upload<Me>('/me/avatar', file));
export const useSetPassword = () =>
  useApiMutation((body: { currentPassword?: string; newPassword: string }) => api<void>('/me/password', { method: 'PUT', body }));
export const useSetPrimaryClan = () =>
  useApiMutation((clanId: ID) => api<Me>('/me/primary-clan', { method: 'PUT', body: { clanId } }));
export const useDisconnectGoogle = () => useApiMutation(() => api<Me>('/auth/google/disconnect', { method: 'POST' }));
export const useDeleteMe = () => useApiMutation(() => api<void>('/me', { method: 'DELETE' }));
export const useUpdatePrefs = () =>
  useApiMutation((body: NotificationPrefs) => api<void>('/me/notification-preferences', { method: 'PUT', body }));

export const useDashboard = (enabled = true) =>
  useQuery({ queryKey: ['me', 'dashboard'], queryFn: () => api<Dashboard>('/me/dashboard'), enabled });

export type NotificationPage = Page<Notification> & { unread: number };
export const useNotifications = (unreadOnly: boolean, page: number, size = 20, enabled = true) =>
  useQuery({
    queryKey: ['me', 'notifications', unreadOnly, page, size],
    queryFn: () => api<NotificationPage>('/me/notifications', { query: { unread: unreadOnly || undefined, page, size } }),
    enabled,
    placeholderData: keepPreviousData,
  });

/**
 * Unread badge count. Normally kept live by the notification stream (see notificationStream.ts);
 * pass poll=true to fall back to checking every 45 s while the tab is visible.
 */
export const useUnreadCount = (enabled: boolean, poll = false) =>
  useQuery({
    queryKey: ['me', 'unread-count'],
    queryFn: () => api<{ unread: number }>('/me/notifications/unread-count'),
    enabled,
    refetchInterval: poll ? 45_000 : false,
    refetchIntervalInBackground: false,
  });

export const useMarkAllRead = () => useApiMutation(() => api<void>('/me/notifications/read-all', { method: 'POST' }), [['me']]);
export const useMarkRead = () =>
  useApiMutation((id: ID) => api<void>(`/me/notifications/${id}/read`, { method: 'POST' }), [['me']]);

// ---------- players ----------

export const usePlayer = (username: string) =>
  useQuery({ queryKey: ['player', username], queryFn: () => api<PlayerProfile>(`/players/${enc(username)}`) });

export const usePlayerGames = (username: string, page: number, size = 10) =>
  useQuery({
    queryKey: ['player', username, 'games', page, size],
    queryFn: () => api<Page<PlayerGame>>(`/players/${enc(username)}/games`, { query: { page, size } }),
    placeholderData: keepPreviousData,
  });

export const useRatingHistory = (username: string) =>
  useQuery({
    queryKey: ['player', username, 'rating-history'],
    queryFn: () => api<RatingPoint[]>(`/players/${enc(username)}/rating-history`),
  });

export const usePlayerSearch = (q: string) =>
  useQuery({
    queryKey: ['player-search', q],
    queryFn: () => api<UserLite[]>('/players/search', { query: { q } }),
    enabled: q.trim().length >= 2,
    staleTime: 30_000,
  });

// ---------- clans ----------

export type ClanListParams = {
  q?: string;
  sort?: 'elo' | 'members' | 'name' | 'new';
  accepting?: boolean;
  page?: number;
  size?: number;
}
export const useClans = (params: ClanListParams) =>
  useQuery({
    queryKey: ['clans', params],
    queryFn: () => api<Page<ClanSummary>>('/clans', { query: params }),
    placeholderData: keepPreviousData,
  });

export const useClan = (slug: string | undefined) =>
  useQuery({
    queryKey: ['clan', slug],
    queryFn: () => api<ClanDetail>(`/clans/${enc(slug ?? '')}`),
    enabled: !!slug,
    retry: (count, err) => count < 2 && !(err as { status?: number }).status,
  });

export const useUpdateClan = (slug: string) =>
  useApiMutation((body: UpdateClanRequest) => api<ClanDetail>(`/clans/${enc(slug)}`, { method: 'PATCH', body }));
export const useUploadClanLogo = (slug: string) =>
  useApiMutation((file: File) => upload<ClanDetail>(`/clans/${enc(slug)}/logo`, file));

export const useMembers = (slug: string, params: { q?: string; subteam?: string; page?: number; size?: number }) =>
  useQuery({
    queryKey: ['clan', slug, 'members', params],
    queryFn: () => api<Page<Member>>(`/clans/${enc(slug)}/members`, { query: params }),
    placeholderData: keepPreviousData,
  });

export const useSetRoles = (slug: string) =>
  useApiMutation((v: { userId: ID; roles: ('ADMIN' | 'HOST')[] }) =>
    api<Member>(`/clans/${enc(slug)}/members/${v.userId}/roles`, { method: 'PUT', body: { roles: v.roles } }));
export const useSetMemberSubteam = (slug: string) =>
  useApiMutation((v: { userId: ID; subteamId: ID | null }) =>
    api<Member>(`/clans/${enc(slug)}/members/${v.userId}/subteam`, { method: 'PUT', body: { subteamId: v.subteamId } }));
export const useRemoveMember = (slug: string) =>
  useApiMutation((userId: ID) => api<void>(`/clans/${enc(slug)}/members/${userId}`, { method: 'DELETE' }));
export const useLeaveClan = () =>
  useApiMutation((v: { slug: string; userId: ID }) => api<void>(`/clans/${enc(v.slug)}/members/${v.userId}`, { method: 'DELETE' }));
export const useTransferOwnership = (slug: string) =>
  useApiMutation((userId: ID) => api<ClanDetail>(`/clans/${enc(slug)}/transfer-ownership`, { method: 'POST', body: { userId } }));
export const useAddMember = (slug: string) =>
  useApiMutation((username: string) => api<Member>(`/clans/${enc(slug)}/members`, { method: 'POST', body: { username }, idempotent: true }));

// join requests
export const useCreateJoinRequest = () =>
  useApiMutation((v: { slug: string; message?: string }) =>
    api<JoinRequest>(`/clans/${enc(v.slug)}/join-requests`, { method: 'POST', body: { message: v.message || null }, idempotent: true }));
export const useWithdrawJoinRequest = () =>
  useApiMutation((v: { slug: string; id: ID }) => api<void>(`/clans/${enc(v.slug)}/join-requests/${v.id}`, { method: 'DELETE' }));
export const useJoinRequests = (slug: string, status = 'PENDING') =>
  useQuery({
    queryKey: ['clan', slug, 'join-requests', status],
    queryFn: () => api<JoinRequest[]>(`/clans/${enc(slug)}/join-requests`, { query: { status } }),
  });
export const useDecideJoinRequest = (slug: string) =>
  useApiMutation((v: { id: ID; decision: 'APPROVE' | 'DECLINE'; subteamId?: ID | null }) =>
    api<JoinRequest>(`/clans/${enc(slug)}/join-requests/${v.id}/decision`, {
      method: 'POST',
      body: { decision: v.decision, subteamId: v.subteamId ?? null },
    }));

// subteams
export const useSubteams = (slug: string) =>
  useQuery({ queryKey: ['clan', slug, 'subteams'], queryFn: () => api<Subteam[]>(`/clans/${enc(slug)}/subteams`) });
export const useSubteam = (slug: string, team: string) =>
  useQuery({
    queryKey: ['clan', slug, 'subteam', team],
    queryFn: () => api<SubteamDetail>(`/clans/${enc(slug)}/subteams/${enc(team)}`),
    enabled: !!team,
  });
export const useCreateSubteam = (slug: string) =>
  useApiMutation((body: { name: string; captainIds?: ID[]; memberIds?: ID[] }) =>
    api<Subteam>(`/clans/${enc(slug)}/subteams`, { method: 'POST', body, idempotent: true }));
export const useUpdateSubteam = (slug: string) =>
  useApiMutation((v: { team: string; name?: string; captainIds?: ID[] }) =>
    api<SubteamDetail>(`/clans/${enc(slug)}/subteams/${enc(v.team)}`, {
      method: 'PATCH',
      body: { name: v.name, captainIds: v.captainIds },
    }));
export const useSetSubteamMembers = (slug: string) =>
  useApiMutation((v: { team: string; memberIds: ID[] }) =>
    api<SubteamDetail>(`/clans/${enc(slug)}/subteams/${enc(v.team)}/members`, { method: 'PUT', body: { memberIds: v.memberIds } }));
export const useDeleteSubteam = (slug: string) =>
  useApiMutation((team: string) => api<void>(`/clans/${enc(slug)}/subteams/${enc(team)}`, { method: 'DELETE' }));

export const useClanLeaderboard = (slug: string, type: 'players' | 'titles' | 'subteams', top?: number) =>
  useQuery({
    queryKey: ['clan', slug, 'leaderboard', type, top],
    queryFn: () => api<ClanLeaderboard>(`/clans/${enc(slug)}/leaderboards`, { query: { type, top } }),
  });

export const useClanResults = (slug: string, limit = 5) =>
  useQuery({
    queryKey: ['clan', slug, 'results', limit],
    queryFn: () => api<RecentResult[]>(`/clans/${enc(slug)}/results`, { query: { limit } }),
  });

export const useClanTournaments = (slug: string, status?: string) =>
  useQuery({
    queryKey: ['clan', slug, 'tournaments', status ?? 'all'],
    queryFn: () => api<TournamentSummary[]>(`/clans/${enc(slug)}/tournaments`, { query: { status } }),
  });

// ---------- tournaments ----------

export const useTournamentBySlug = (clanSlug: string, tslug: string) =>
  useQuery({
    queryKey: ['tournament', 'slug', clanSlug, tslug],
    queryFn: () => api<Tournament>(`/clans/${enc(clanSlug)}/tournaments/${enc(tslug)}`),
    retry: false,
  });

export const useCreateTournament = (clanSlug: string) =>
  useApiMutation((body: CreateTournamentRequest) =>
    api<{ id: ID; status: string; url: string; version: number }>(`/clans/${enc(clanSlug)}/tournaments`, {
      method: 'POST',
      body,
      idempotent: true,
    }));
export const useUpdateTournament = () =>
  useApiMutation((v: { id: ID; body: Partial<CreateTournamentRequest> & { version: number } }) =>
    api<Tournament>(`/tournaments/${v.id}`, { method: 'PATCH', body: v.body }));
export const usePublishTournament = () =>
  useApiMutation((v: { id: ID; version: number }) => api<Tournament>(`/tournaments/${v.id}/publish`, { method: 'POST', body: { version: v.version } }));
export const useCancelTournament = () =>
  useApiMutation((v: { id: ID; version: number }) => api<Tournament>(`/tournaments/${v.id}/cancel`, { method: 'POST', body: { version: v.version } }));

export const useOverview = (id: ID | undefined) =>
  useQuery({
    queryKey: ['tournament', id, 'overview'],
    queryFn: () => api<TournamentOverview>(`/tournaments/${id}/overview`),
    enabled: !!id,
  });
export const useTournamentAdmin = (id: ID | undefined) =>
  useQuery({
    queryKey: ['tournament', id, 'admin'],
    queryFn: () => api<TournamentAdminView>(`/tournaments/${id}/admin`),
    enabled: !!id,
  });
export const useEntries = (id: ID | undefined) =>
  useQuery({ queryKey: ['tournament', id, 'entries'], queryFn: () => api<Entry[]>(`/tournaments/${id}/entries`), enabled: !!id });
export const useEntryOptions = (id: ID | undefined, enabled = true) =>
  useQuery({
    queryKey: ['tournament', id, 'entry-options'],
    queryFn: () => api<EntryOption[]>(`/tournaments/${id}/entry-options`),
    enabled: !!id && enabled,
  });
export const useRosterWarnings = (id: ID | undefined) =>
  useQuery({
    queryKey: ['tournament', id, 'roster-warnings'],
    queryFn: () => api<RosterWarning[]>(`/tournaments/${id}/roster-warnings`),
    enabled: !!id,
  });
export const useEnterTournament = (id: ID) =>
  useApiMutation((v: { type: ParticipantType; refId: ID; roster?: ID[] }) =>
    api<Entry>(`/tournaments/${id}/entries`, { method: 'POST', body: v, idempotent: true }));
export const useDecideEntry = (id: ID) =>
  useApiMutation((v: { entryId: ID; decision: 'ACCEPT' | 'REJECT' }) =>
    api<Entry>(`/tournaments/${id}/entries/${v.entryId}/decision`, { method: 'POST', body: { decision: v.decision } }));
export const useSetRoster = (id: ID) =>
  useApiMutation((v: { entryId: ID; roster: ID[] }) =>
    api<Entry>(`/tournaments/${id}/entries/${v.entryId}/roster`, { method: 'PUT', body: { roster: v.roster } }));
export const useUnlockRoster = (id: ID) =>
  useApiMutation((entryId: ID) => api<Entry>(`/tournaments/${id}/entries/${entryId}/unlock-roster`, { method: 'POST' }));
export const useWithdrawEntry = (id: ID) =>
  useApiMutation((entryId: ID) => api<void>(`/tournaments/${id}/entries/${entryId}`, { method: 'DELETE' }));
export const useSetSeeds = (id: ID) =>
  useApiMutation((seeds: { entryId: ID; seed: number }[]) => api<Entry[]>(`/tournaments/${id}/seeds`, { method: 'PUT', body: { seeds } }));
export const useLockTournament = (id: ID) =>
  useApiMutation((v: { version: number; dryRun: boolean }) => api<LockResult>(`/tournaments/${id}/lock`, { method: 'POST', body: v }));

export const useBracket = (id: ID | undefined, enabled = true) =>
  useQuery({ queryKey: ['tournament', id, 'bracket'], queryFn: () => api<Bracket>(`/tournaments/${id}/bracket`), enabled: !!id && enabled });
export const useStandings = (id: ID | undefined) =>
  useQuery({ queryKey: ['tournament', id, 'standings'], queryFn: () => api<StandingsTable[]>(`/tournaments/${id}/standings`), enabled: !!id });

export const fetchExport = (id: ID, type: ExportText['type'], round?: number | null) =>
  api<ExportText>(`/tournaments/${id}/export`, { query: { type, round: round ?? undefined } });

// ---------- matches ----------

export const useMatch = (id: ID | undefined) =>
  useQuery({ queryKey: ['match', id], queryFn: () => api<Match>(`/matches/${id}`), enabled: !!id });
export const useSubmitLineup = (matchId: ID) =>
  useApiMutation((body: LineupRequest) => api<LineupResponse>(`/matches/${matchId}/lineup`, { method: 'PUT', body }));
export const useRecordResult = (matchId: ID) =>
  useApiMutation((body: ResultRequest) => api<ResultResponse>(`/matches/${matchId}/result`, { method: 'PUT', body }));
export const useWalkover = (matchId: ID) =>
  useApiMutation((body: { winner: Side; version: number; note?: string | null }) =>
    api<ResultResponse>(`/matches/${matchId}/walkover`, { method: 'POST', body }));
export const useWalkoverAny = () =>
  useApiMutation((v: { matchId: ID; winner: Side; version: number; note?: string | null }) =>
    api<ResultResponse>(`/matches/${v.matchId}/walkover`, { method: 'POST', body: { winner: v.winner, version: v.version, note: v.note ?? null } }));
export const useDispute = () =>
  useApiMutation((v: { matchId: ID; reason: string }) => api<Match>(`/matches/${v.matchId}/dispute`, { method: 'POST', body: { reason: v.reason } }));
export const useApproveResult = () => useApiMutation((matchId: ID) => api<Match>(`/matches/${matchId}/approve`, { method: 'POST' }));
/** Host keeps a disputed result; it goes back to the super admin for approval. */
export const useSettleDispute = () =>
  useApiMutation((v: { matchId: ID; version: number; note: string }) =>
    api<Match>(`/matches/${v.matchId}/settle`, { method: 'POST', body: { version: v.version, note: v.note } }));
export const useVoidMatch = () =>
  useApiMutation((v: { matchId: ID; version: number; reason: string; advance?: Side | null }) =>
    api<Match>(`/matches/${v.matchId}/void`, { method: 'POST', body: { version: v.version, reason: v.reason, advance: v.advance ?? null } }));
export const useScheduleMatch = () =>
  useApiMutation((v: { matchId: ID; version: number; scheduledAt: string | null }) =>
    api<Match>(`/matches/${v.matchId}/schedule`, { method: 'PUT', body: { version: v.version, scheduledAt: v.scheduledAt } }));
export const useRetireEntry = (tournamentId: ID) =>
  useApiMutation((v: { entryId: ID; reason: string }) =>
    api<void>(`/tournaments/${tournamentId}/entries/${v.entryId}/retire`, { method: 'POST', body: { reason: v.reason } }));

// ---------- global leaderboards ----------

export const usePlayerLeaderboard = (params: { platform?: string; clan?: string; page: number; size?: number }) =>
  useQuery({
    queryKey: ['leaderboard', 'players', params],
    queryFn: () => api<PlayerLeaderboard>('/leaderboards/players', { query: params }),
    placeholderData: keepPreviousData,
  });
export const useGlobalClanLeaderboard = (page: number, size = 20) =>
  useQuery({
    queryKey: ['leaderboard', 'clans', page, size],
    queryFn: () => api<Page<ClanLeaderboardRow>>('/leaderboards/clans', { query: { page, size } }),
    placeholderData: keepPreviousData,
  });

// ---------- super admin ----------

export const useAdminClans = (q: string, page: number) =>
  useQuery({
    queryKey: ['admin', 'clans', q, page],
    queryFn: () => api<Page<AdminClan>>('/admin/clans', { query: { q, page, size: 20 } }),
    placeholderData: keepPreviousData,
  });
export const useRegisterClan = () =>
  useApiMutation((body: RegisterClanRequest) => api<RegisterClanResponse>('/admin/clans', { method: 'POST', body, idempotent: true }));
export const useAdminUpdateClan = () =>
  useApiMutation((v: { id: ID; body: { name?: string; slug?: string; bio?: string | null; timezone?: string; theme?: { primary: string; secondary: string } } }) =>
    api<AdminClan>(`/admin/clans/${v.id}`, { method: 'PATCH', body: v.body }));
export const useAdminSetClanStatus = () =>
  useApiMutation((v: { id: ID; status: ClanStatus }) => api<AdminClan>(`/admin/clans/${v.id}/status`, { method: 'PATCH', body: { status: v.status } }));
export const useAdminTransferOwner = () =>
  useApiMutation((v: { id: ID; username: string }) =>
    api<AdminClan>(`/admin/clans/${v.id}/transfer-owner`, { method: 'POST', body: { username: v.username } }));
export const useAdminUploadLogo = () =>
  useApiMutation((v: { id: ID; file: File }) => upload<AdminClan>(`/admin/clans/${v.id}/logo`, v.file));
export const useSlugAvailable = (slug: string) =>
  useQuery({
    queryKey: ['admin', 'slug-available', slug],
    queryFn: () => api<{ slug: string; available: boolean; reason?: string }>('/admin/clans/slug-available', { query: { slug } }),
    enabled: slug.length >= 2,
    staleTime: 10_000,
  });
export const useAdminResults = (approval: 'PENDING' | 'DISPUTED' | 'APPROVED', page: number) =>
  useQuery({
    queryKey: ['admin', 'results', approval, page],
    queryFn: () => api<Page<AdminResultRow>>('/admin/results', { query: { approval, page, size: 20 } }),
    placeholderData: keepPreviousData,
  });
export const useAudit = (params: { action?: string; clanId?: string; from?: string; to?: string; page: number }) =>
  useQuery({
    queryKey: ['admin', 'audit', params],
    queryFn: () => api<Page<AuditEntry>>('/admin/audit', { query: { ...params, size: 30 } }),
    placeholderData: keepPreviousData,
  });

// ---------- owner invites ----------

export const useInvite = (token: string) =>
  useQuery({ queryKey: ['invite', token], queryFn: () => api<OwnerInviteInfo>(`/invites/${enc(token)}`), retry: false });
export const useClaimInvite = () =>
  useApiMutation((token: string) => api<ClanDetail>(`/invites/${enc(token)}/claim`, { method: 'POST' }));
