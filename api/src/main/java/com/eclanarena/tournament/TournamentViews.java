package com.eclanarena.tournament;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.fixtures.RoundLabels;
import com.eclanarena.results.Match;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.user.User;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds tournament, entry and match DTOs with one batch of lookups per tournament. */
@Component
public class TournamentViews {
    private final Repos.EntryRepo entries;
    private final Repos.ClanRepo clans;
    private final Repos.SubteamRepo subteams;
    private final Repos.MatchRepo matches;
    private final Views views;
    private final TournamentAccess access;

    public TournamentViews(Repos.EntryRepo entries, Repos.ClanRepo clans, Repos.SubteamRepo subteams,
                           Repos.MatchRepo matches, Views views, TournamentAccess access) {
        this.entries = entries;
        this.clans = clans;
        this.subteams = subteams;
        this.matches = matches;
        this.views = views;
        this.access = access;
    }

    /** Everything needed to render one tournament for the current caller. */
    public final class Ctx {
        public final Tournament t;
        public final Clan clan;
        public final Map<String, Entry> entryById = new HashMap<>();
        public final Map<String, Dto.UserLite> users = new HashMap<>();
        public final Map<String, String> logoByEntry = new HashMap<>();
        public final Map<String, String> clanSlugByEntry = new HashMap<>();
        public final Map<String, Boolean> managesEntry = new HashMap<>();
        public final boolean canManage;

        Ctx(Tournament t, Clan clan, List<Entry> list, Collection<String> extraUserIds) {
            this.t = t;
            this.clan = clan;
            this.canManage = access.canManage(t, clan);
            Set<String> userIds = new HashSet<>(extraUserIds);
            Set<String> clanIds = new HashSet<>();
            Set<String> teamIds = new HashSet<>();
            for (Entry e : list) {
                entryById.put(e.id, e);
                userIds.addAll(e.roster);
                if ("PLAYER".equals(e.type)) userIds.add(e.refId);
                if ("CLAN".equals(e.type)) clanIds.add(e.refId);
                if ("SUBTEAM".equals(e.type)) teamIds.add(e.refId);
            }
            Map<String, Subteam> teams = new HashMap<>();
            subteams.findByIdIn(teamIds).forEach(st -> {
                teams.put(st.id, st);
                clanIds.add(st.clanId);
            });
            Map<String, Clan> clanMap = new HashMap<>();
            clans.findByIdIn(clanIds).forEach(c -> clanMap.put(c.id, c));
            Map<String, User> us = views.usersById(userIds);
            us.forEach((k, v) -> users.put(k, Views.userLite(v)));
            for (Entry e : list) {
                switch (e.type) {
                    case "PLAYER" -> logoByEntry.put(e.id, us.containsKey(e.refId) ? us.get(e.refId).avatarUrl : null);
                    case "CLAN" -> {
                        Clan c = clanMap.get(e.refId);
                        logoByEntry.put(e.id, c == null ? null : c.logoUrl);
                        clanSlugByEntry.put(e.id, c == null ? null : c.slug);
                    }
                    case "SUBTEAM" -> {
                        Subteam st = teams.get(e.refId);
                        Clan c = st == null ? null : clanMap.get(st.clanId);
                        logoByEntry.put(e.id, c == null ? null : c.logoUrl);
                        clanSlugByEntry.put(e.id, c == null ? null : c.slug);
                    }
                    default -> { }
                }
            }
        }

        public boolean manages(Entry e) {
            if (e == null) return false;
            return managesEntry.computeIfAbsent(e.id, k -> access.managesEntry(e));
        }

        public Entry entry(String id) {
            return id == null ? null : entryById.get(id);
        }

        public Dto.UserLite user(String id) {
            return id == null ? null : users.get(id);
        }

        public String label(Match m) {
            return RoundLabels.label(m.stage, m.round, m.groupId, t.knockoutRounds);
        }
    }

    public Ctx ctx(Tournament t, Clan clan) {
        return new Ctx(t, clan, entries.findByTournamentIdOrderBySeedAscCreatedAtAsc(t.id), List.of());
    }

    public Ctx ctx(Tournament t, Clan clan, List<Match> ms) {
        Set<String> extra = new HashSet<>();
        for (Match m : ms) {
            for (Match.Game g : m.games) {
                extra.add(g.homePlayerId);
                extra.add(g.awayPlayerId);
            }
            if (m.dispute != null) {
                extra.add(m.dispute.by);
                if (m.dispute.settledBy != null) extra.add(m.dispute.settledBy);
            }
            if (m.voided != null && m.voided.by != null) extra.add(m.voided.by);
        }
        return new Ctx(t, clan, entries.findByTournamentIdOrderBySeedAscCreatedAtAsc(t.id), extra);
    }

    // ---------- tournaments ----------

    public Dto.TournamentSummary summary(Tournament t, Clan clan, long entriesCount, Boolean canEnter) {
        int[] progress = progress(t);
        return new Dto.TournamentSummary(t.id, t.slug, t.name, Views.clanLite(clan), t.participantType, t.structure,
                t.entryPolicy, t.matchFormat, t.rated, t.status, entriesCount, t.maxEntries,
                progress == null ? null : progress[0], t.totalRounds, t.registrationClosesAt, t.startsAt, canEnter,
                t.versionValue());
    }

    /** [currentRound] as an overall round number (group rounds first, then knockout rounds). */
    private int[] progress(Tournament t) {
        if (t.totalRounds == null) return null;
        if ("COMPLETED".equals(t.status)) return new int[]{t.totalRounds};
        List<Match> ms = matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id);
        int current = t.totalRounds;
        for (Match m : ms) {
            if (m.hasResult() || "VOID".equals(m.status)) continue;
            int overall = "KNOCKOUT".equals(m.stage) ? t.groupRounds + m.round : m.round;
            current = Math.min(current, overall);
        }
        if (!t.knockoutGenerated && "GROUPS_THEN_KNOCKOUT".equals(t.structure) && current > t.groupRounds) current = t.groupRounds;
        return new int[]{current};
    }

    public Dto.TournamentDto full(Ctx c, Boolean canEnter) {
        Tournament t = c.t;
        long count = c.entryById.values().stream().filter(e -> !"REJECTED".equals(e.status) && !"WITHDRAWN".equals(e.status)).count();
        Dto.TournamentSummary s = summary(t, c.clan, count, canEnter);
        Map<String, Dto.UserLite> hostLites = views.liteById(t.hostIds);
        List<Dto.UserLite> hosts = t.hostIds.stream().map(hostLites::get).filter(java.util.Objects::nonNull).toList();
        List<Dto.InvitedDto> invited = new ArrayList<>();
        for (Tournament.Invite inv : t.invited) invited.add(new Dto.InvitedDto(inv.type, inv.refId, inviteName(inv)));
        Entry winner = c.entry(t.winnerEntryId), runner = c.entry(t.runnerUpEntryId);
        Entry mine = myEntry(c);
        return new Dto.TournamentDto(s.id(), s.slug(), s.name(), s.hostClan(), s.participantType(), s.structure(),
                s.entryPolicy(), s.matchFormat(), s.rated(), s.status(), s.entriesCount(), s.maxEntries(), s.currentRound(),
                s.totalRounds(), s.registrationClosesAt(), s.startsAt(), s.canEnter(), s.version(), t.description, invited,
                t.points, t.groups, t.walkoverScore, t.roundIntervalDays, hosts,
                winner == null ? null : new Dto.EntryName(winner.id, winner.displayName),
                runner == null ? null : new Dto.EntryName(runner.id, runner.displayName),
                c.canManage, access.canSetRated(c.clan), mine == null ? null : entry(c, mine, false), t.createdAt,
                t.doubleRoundRobin);
    }

    private String inviteName(Tournament.Invite inv) {
        return switch (inv.type) {
            case "CLAN" -> clans.findById(inv.refId).map(x -> x.name).orElse("Unknown clan");
            // subteams can come from other clans, so name the clan too
            case "SUBTEAM" -> subteams.findById(inv.refId)
                    .map(x -> x.name + clans.findById(x.clanId).map(cl -> " (" + cl.name + ")").orElse(""))
                    .orElse("Unknown subteam");
            default -> {
                Dto.UserLite u = views.liteById(List.of(inv.refId)).get(inv.refId);
                yield u == null ? "Unknown player" : u.displayName();
            }
        };
    }

    /** The caller's own entry: the one they play in, or else one they manage. */
    public Entry myEntry(Ctx c) {
        String uid = CurrentUser.idOrNull();
        if (uid == null) return null;
        Entry managed = null;
        for (Entry e : c.entryById.values()) {
            if ("REJECTED".equals(e.status) || "WITHDRAWN".equals(e.status)) continue;
            if (e.roster.contains(uid) || ("PLAYER".equals(e.type) && uid.equals(e.refId))) return e;
            if (managed == null && c.manages(e)) managed = e;
        }
        return managed;
    }

    // ---------- entries ----------

    public Dto.EntryDto entry(Ctx c, Entry e, boolean withCandidates) {
        boolean manages = c.manages(e);
        List<Dto.UserLite> roster = e.roster.stream().map(c::user).filter(java.util.Objects::nonNull).toList();
        List<Dto.UserLite> candidates = null;
        if (withCandidates && manages && !"PLAYER".equals(e.type)) {
            Map<String, Dto.UserLite> pool = views.liteById(access.rosterPool(e));
            candidates = new ArrayList<>(pool.values());
            candidates.sort(java.util.Comparator.comparing(Dto.UserLite::displayName, String.CASE_INSENSITIVE_ORDER));
        }
        return new Dto.EntryDto(e.id, e.tournamentId, e.type, e.refId, e.displayName, c.logoByEntry.get(e.id),
                c.clanSlugByEntry.get(e.id), roster, e.rosterLocked, e.seed, e.groupId, e.status, manages, candidates);
    }

    // ---------- matches ----------

    public Dto.EntryRef ref(Ctx c, String entryId) {
        Entry e = c.entry(entryId);
        if (e == null) return null;
        return new Dto.EntryRef(e.id, e.displayName, c.logoByEntry.get(e.id), e.type, e.refId);
    }

    public Dto.MatchDto match(Ctx c, Match m) {
        Entry home = c.entry(m.homeEntryId), away = c.entry(m.awayEntryId);
        boolean managesHome = c.manages(home), managesAway = c.manages(away);
        boolean homeSubmitted = m.lineups.home != null, awaySubmitted = m.lineups.away != null;
        boolean deadlinePassed = m.deadline != null && m.deadline.isBefore(Instant.now());
        boolean revealAll = c.canManage || (homeSubmitted && awaySubmitted) || deadlinePassed || m.hasResult();
        Dto.LineupDto hl = homeSubmitted && (revealAll || managesHome) ? lineup(c, m.lineups.home) : null;
        Dto.LineupDto al = awaySubmitted && (revealAll || managesAway) ? lineup(c, m.lineups.away) : null;

        List<Dto.GameDto> games = m.games.stream().map(g -> new Dto.GameDto(g.order, c.user(g.homePlayerId),
                c.user(g.awayPlayerId), g.homeGoals, g.awayGoals, g.decider)).toList();
        Dto.MatchResultDto result = m.result == null ? null : new Dto.MatchResultDto(m.result.homeScore,
                m.result.awayScore, m.result.winner, m.result.winnerEntryId, m.result.decidedBy, m.result.tieBreakNote,
                m.result.homeGoals, m.result.awayGoals);
        Dto.DisputeDto dispute = m.dispute == null ? null : new Dto.DisputeDto(c.user(m.dispute.by), m.dispute.reason,
                m.dispute.at, c.user(m.dispute.settledBy), m.dispute.settledAt, m.dispute.settlement, m.dispute.settlementNote);
        Dto.VoidDto voided = m.voided == null ? null : new Dto.VoidDto(c.user(m.voided.by), m.voided.reason, m.voided.at);

        boolean ongoing = "ONGOING".equals(c.t.status);
        boolean bothSides = home != null && away != null;
        boolean team = !c.t.isPlayer();
        boolean scheduled = "SCHEDULED".equals(m.status);
        boolean canRecord = ongoing && scheduled && bothSides && (c.canManage || managesHome || managesAway);
        boolean canEdit = (ongoing || "COMPLETED".equals(c.t.status)) && m.hasResult() && !"BYE".equals(m.status) && c.canManage;
        boolean lineupOpen = ongoing && scheduled && bothSides && team && !deadlinePassed;
        boolean canLineupHome = lineupOpen && managesHome && !(homeSubmitted && awaySubmitted);
        boolean canLineupAway = lineupOpen && managesAway && !(homeSubmitted && awaySubmitted);
        String uid = CurrentUser.idOrNull();
        boolean canDispute = m.hasResult() && !"BYE".equals(m.status) && "PENDING".equals(m.approval)
                && (m.dispute == null || m.dispute.settledAt == null)
                && (managesHome || managesAway) && uid != null && !uid.equals(m.recordedBy) && !CurrentUser.superAdmin();
        // the super admin approves pending results; a disputed one must first be settled by the host
        boolean canApprove = CurrentUser.superAdmin() && m.hasResult() && !"BYE".equals(m.status) && "PENDING".equals(m.approval);
        boolean canSettle = c.canManage && m.hasResult() && "DISPUTED".equals(m.approval);
        boolean canVoid = c.canManage && ongoing && !"BYE".equals(m.status) && !"VOID".equals(m.status)
                && (bothSides || !"KNOCKOUT".equals(m.stage));
        boolean canSchedule = ongoing && scheduled && bothSides && (c.canManage || managesHome || managesAway);
        var perms = new Dto.MatchPermissions(canRecord, canEdit, canLineupHome, canLineupAway, canDispute, canApprove,
                canSettle, canVoid, canSchedule);

        Dto.Rosters rosters = null;
        if (bothSides && (canRecord || canEdit || canLineupHome || canLineupAway)) {
            rosters = new Dto.Rosters(rosterOf(c, home), rosterOf(c, away));
        }
        return new Dto.MatchDto(m.id, m.tournamentId, m.stage, m.round, c.label(m), m.groupId, m.bracketSlot, m.leg,
                ref(c, m.homeEntryId), ref(c, m.awayEntryId), m.deadline, m.status,
                new Dto.LineupsDto(hl, al, homeSubmitted, awaySubmitted), games, result, m.approval, dispute,
                m.recordedAt, m.versionValue(), perms, rosters, m.scheduledAt, voided);
    }

    private List<Dto.UserLite> rosterOf(Ctx c, Entry e) {
        List<String> ids = "PLAYER".equals(e.type) ? List.of(e.refId) : e.roster;
        return ids.stream().map(c::user).filter(java.util.Objects::nonNull).toList();
    }

    private Dto.LineupDto lineup(Ctx c, Match.Lineup l) {
        return new Dto.LineupDto(l.starters.stream().map(c::user).filter(java.util.Objects::nonNull).toList(),
                l.subs.stream().map(c::user).filter(java.util.Objects::nonNull).toList(), l.submittedAt);
    }
}
