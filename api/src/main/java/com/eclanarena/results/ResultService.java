package com.eclanarena.results;

import com.eclanarena.admin.AuditService;
import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.ratings.RatingEvent;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentAccess;
import com.eclanarena.tournament.TournamentProgress;
import com.eclanarena.tournament.TournamentViews;
import com.eclanarena.user.User;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Lineups, game scores, walkovers, disputes and approvals. */
@Service
public class ResultService {
    private final Repos.MatchRepo matches;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    private final Repos.UserRepo users;
    private final Repos.ClanRepo clans;
    private final Repos.RatingEventRepo ratingEvents;
    private final TournamentAccess access;
    private final ClanAccess clanAccess;
    private final TournamentViews views;
    private final BracketService brackets;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final NotificationService notifications;

    public ResultService(Repos.MatchRepo matches, Repos.TournamentRepo tournaments, Repos.EntryRepo entries,
                         Repos.UserRepo users, Repos.ClanRepo clans, Repos.RatingEventRepo ratingEvents,
                         TournamentAccess access, ClanAccess clanAccess, TournamentViews views, BracketService brackets,
                         ApplicationEventPublisher events, AuditService audit, NotificationService notifications) {
        this.matches = matches;
        this.tournaments = tournaments;
        this.entries = entries;
        this.users = users;
        this.clans = clans;
        this.ratingEvents = ratingEvents;
        this.access = access;
        this.clanAccess = clanAccess;
        this.views = views;
        this.brackets = brackets;
        this.events = events;
        this.audit = audit;
        this.notifications = notifications;
    }

    private record Loaded(Match m, Tournament t, Clan clan) {}

    private Loaded load(String matchId) {
        Match m = matches.findById(matchId == null ? "" : matchId).orElseThrow(() -> ApiException.notFound("Match"));
        Tournament t = access.load(m.tournamentId);
        Clan clan = access.hostClan(t);
        return new Loaded(m, t, clan);
    }

    public Dto.MatchDto get(String matchId) {
        Loaded l = load(matchId);
        return views.match(views.ctx(l.t, l.clan, List.of(l.m)), l.m);
    }

    // ---------- lineups ----------

    public record LineupRequest(String side, List<String> starters, List<String> subs) {}

    @Transactional
    public Dto.LineupResponse submitLineup(String matchId, LineupRequest req) {
        CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        Tournament t = l.t;
        if (t.isPlayer()) throw ApiException.invalidState("Single player matches don't use lineups.");
        if (!"ONGOING".equals(t.status) || !"SCHEDULED".equals(m.status)) throw ApiException.invalidState("Lineups are closed for this match.");
        if (m.homeEntryId == null || m.awayEntryId == null) throw ApiException.invalidState("Both sides aren't known yet.");
        boolean home = "HOME".equals(req.side());
        if (!home && !"AWAY".equals(req.side())) throw ApiException.validation("Side must be HOME or AWAY.");
        Entry entry = entries.findById(home ? m.homeEntryId : m.awayEntryId).orElseThrow(() -> ApiException.notFound("Entry"));
        if (!access.managesEntry(entry)) throw ApiException.forbidden("Only that side's captains and admins can submit its lineup.");
        if (m.deadline != null && m.deadline.isBefore(Instant.now())) throw ApiException.invalidState("The lineup deadline has passed.");
        if (m.lineups.home != null && m.lineups.away != null) throw ApiException.invalidState("Both lineups are in; they can't change now.");

        List<String> starters = req.starters() == null ? List.of() : req.starters();
        List<String> subs = req.subs() == null ? List.of() : req.subs();
        if (starters.size() != t.matchFormat.starters) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Pick exactly " + t.matchFormat.starters + " starters.", "starters");
        }
        if (subs.size() > t.matchFormat.subs) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Pick up to " + t.matchFormat.subs + " subs.", "subs");
        }
        Set<String> seen = new HashSet<>();
        List<String> all = new ArrayList<>(starters);
        all.addAll(subs);
        for (int i = 0; i < all.size(); i++) {
            String p = all.get(i);
            String path = i < starters.size() ? "starters[" + i + "]" : "subs[" + (i - starters.size()) + "]";
            if (!seen.add(p)) throw ApiException.unprocessable("PLAYER_USED_TWICE", "Each player can appear once in a lineup.", path);
            if (!entry.roster.contains(p)) throw ApiException.unprocessable("PLAYER_NOT_ON_ROSTER", "That player isn't on the roster.", path);
        }
        Match.Lineup lineup = new Match.Lineup();
        lineup.starters = new ArrayList<>(starters);
        lineup.subs = new ArrayList<>(subs);
        lineup.submittedAt = Instant.now();
        lineup.submittedBy = CurrentUser.idOrNull();
        if (home) m.lineups.home = lineup;
        else m.lineups.away = lineup;
        matches.save(m);

        Entry other = entries.findById(home ? m.awayEntryId : m.homeEntryId).orElse(null);
        if (other != null) {
            notifications.notify(access.entryManagers(other), "LINEUP_SUBMITTED",
                    entry.displayName + " submitted lineups for " + views.ctx(t, l.clan).label(m),
                    TournamentProgress.link(t, l.clan) + "/matches/" + m.id + "/lineup", Map.of("matchId", m.id));
        }
        boolean opponent = home ? m.lineups.away != null : m.lineups.home != null;
        return new Dto.LineupResponse(req.side(), lineup.submittedAt, opponent);
    }

    // ---------- results ----------

    public record GameInput(Integer order, String homePlayerId, String awayPlayerId, Integer homeGoals, Integer awayGoals,
                            Boolean decider) {}

    public record ResultRequest(Long version, List<GameInput> games, String tieBreakWinner, String tieBreakNote,
                                String editReason, Boolean override) {}

    @Transactional
    public Dto.ResultResponse record(String matchId, ResultRequest req) {
        CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        Tournament t = l.t;
        Clan clan = l.clan;
        boolean edit = m.hasResult();
        if ("BYE".equals(m.status) || "VOID".equals(m.status)) throw ApiException.invalidState("This match has no result to record.");
        if (!"ONGOING".equals(t.status) && !(edit && "COMPLETED".equals(t.status))) {
            throw ApiException.invalidState("Results can only be recorded while the tournament is ongoing.");
        }
        if (m.homeEntryId == null || m.awayEntryId == null) throw ApiException.invalidState("Both sides aren't known yet.");
        Entry home = entries.findById(m.homeEntryId).orElseThrow(() -> ApiException.notFound("Entry"));
        Entry away = entries.findById(m.awayEntryId).orElseThrow(() -> ApiException.notFound("Entry"));
        boolean host = access.canManage(t, clan);
        if (edit && !host) throw ApiException.forbidden("Only tournament hosts can edit a result.");
        if (!edit && !host && !access.managesEntry(home) && !access.managesEntry(away)) throw ApiException.forbidden();
        if (req.version() == null || req.version() != m.versionValue()) throw ApiException.versionConflict();
        if (edit && (req.editReason() == null || req.editReason().isBlank())) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Say why the result is changing.", "editReason");
        }
        if (edit && brackets.nextRoundPlayed(m)) {
            boolean canOverride = CurrentUser.superAdmin() || clanAccess.isOwner(clan, CurrentUser.idOrNull());
            if (!(Boolean.TRUE.equals(req.override()) && canOverride)) {
                throw ApiException.conflict("NEXT_ROUND_PLAYED",
                        "The next round already has a result. Only the owner or super admin can override.");
            }
        }

        List<Match.Game> games = validateGames(t, m, home, away, req.games());

        boolean knockout = "KNOCKOUT".equals(m.stage);
        int legs = knockout ? BracketService.legs(t, m) : 1;
        boolean decidesTie = knockout && (legs == 1 || m.leg == 2);
        MatchResolver.Score firstLeg = null;
        Match leg1 = null;
        if (knockout && legs == 2 && m.leg == 2) {
            leg1 = brackets.tie(t.id, m.bracketSlot).stream().filter(x -> x.leg == 1).findFirst().orElse(null);
            if (leg1 == null || !leg1.hasResult()) throw ApiException.invalidState("Record the first leg first.");
            firstLeg = swapped(leg1.result);
        }
        if (games.stream().anyMatch(g -> g.decider) && !decidesTie) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Decider games are only for level knockout ties.", "games");
        }
        Match.Result result = MatchResolver.resolve(t.matchFormat, games, decidesTie, firstLeg, req.tieBreakWinner(),
                req.tieBreakNote(), m.homeEntryId, m.awayEntryId);

        Map<String, Object> before = edit ? snapshot(m) : null;
        Instant replayFrom = m.playedAt;
        boolean wasCounted = m.counts();
        boolean settlesDispute = edit && "DISPUTED".equals(m.approval) && m.dispute != null;
        m.games = games;
        m.result = result;
        m.status = "COMPLETED";
        m.recordedBy = CurrentUser.idOrNull();
        m.recordedAt = Instant.now();
        if (m.playedAt == null) m.playedAt = m.recordedAt;
        // every new or changed result waits for the super admin before it counts
        setApproval(m);
        if (settlesDispute) {
            // the host corrected the scores: that settles the dispute, and the result goes back for approval
            m.dispute.settledBy = CurrentUser.idOrNull();
            m.dispute.settledAt = m.recordedAt;
            m.dispute.settlement = "CORRECTED";
            m.dispute.settlementNote = req.editReason().trim();
        }
        matches.save(m);

        String label = t.name + " " + views.ctx(t, clan).label(m);
        if (edit) {
            audit.log("RESULT_EDITED", "MATCH", m.id, label, clan.id, before, snapshot(m), req.editReason().trim());
            if (settlesDispute) {
                audit.log("DISPUTE_SETTLED", "MATCH", m.id, label, clan.id, null, Map.of("settlement", "CORRECTED"),
                        req.editReason().trim());
                notifySettled(l, m, label);
            }
        } else {
            audit.log("RESULT_RECORDED", "MATCH", m.id, label, clan.id, null, snapshot(m), null);
        }
        events.publishEvent(new MatchResultRecorded(t.id, m.id, edit, replayFrom == null ? m.playedAt : replayFrom, true));
        if (wasCounted || m.counts()) events.publishEvent(new MatchResultFinalized(t.id, m.id, m.playedAt));

        // first leg edited after the second leg: the tie aggregate changes too
        if (edit && knockout && legs == 2 && m.leg == 1) {
            Match leg2 = brackets.tie(t.id, m.bracketSlot).stream().filter(x -> x.leg == 2 && x.hasResult()).findFirst().orElse(null);
            if (leg2 != null && "COMPLETED".equals(leg2.status)) {
                String hostPick = "HOST_DECIDES".equals(leg2.result.decidedBy) ? leg2.result.winner : null;
                try {
                    leg2.result = MatchResolver.resolve(t.matchFormat, leg2.games, true, swapped(m.result), hostPick,
                            leg2.result.tieBreakNote, leg2.homeEntryId, leg2.awayEntryId);
                } catch (ApiException e) {
                    throw ApiException.unprocessable("TIE_UNRESOLVED",
                            "This change leaves the tie level. Edit the second leg to settle it.", "games");
                }
                boolean leg2Counted = leg2.counts();
                setApproval(leg2);
                matches.save(leg2);
                events.publishEvent(new MatchResultRecorded(t.id, leg2.id, true, leg2.playedAt, false));
                if (leg2Counted || leg2.counts()) events.publishEvent(new MatchResultFinalized(t.id, leg2.id, leg2.playedAt));
            }
        }
        return response(m);
    }

    /** Results the super admin records count at once; anyone else's wait in PENDING for approval. */
    private static void setApproval(Match m) {
        if (CurrentUser.superAdmin()) {
            m.approval = "APPROVED";
            m.approvedBy = CurrentUser.idOrNull();
            m.approvedAt = Instant.now();
        } else {
            m.approval = "PENDING";
            m.approvedBy = null;
            m.approvedAt = null;
        }
    }

    private static MatchResolver.Score swapped(Match.Result r) {
        return new MatchResolver.Score(r.awayScore, r.homeScore, r.awayGoals, r.homeGoals);
    }

    private List<Match.Game> validateGames(Tournament t, Match m, Entry home, Entry away, List<GameInput> input) {
        if (input == null || input.isEmpty()) throw ApiException.unprocessable("VALIDATION_FAILED", "Enter a score for every game", "games");
        int expected = t.isPlayer() ? 1 : t.matchFormat.games;
        List<Match.Game> out = new ArrayList<>();
        Set<String> homeUsed = new HashSet<>(), awayUsed = new HashSet<>();
        int regular = 0, deciders = 0;
        List<GameInput> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparing(g -> g.order() == null ? 0 : g.order()));
        for (int i = 0; i < sorted.size(); i++) {
            GameInput g = sorted.get(i);
            boolean decider = Boolean.TRUE.equals(g.decider());
            String path = "games[" + i + "]";
            if (g.homeGoals() == null || g.awayGoals() == null) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Enter a score for every game", path);
            }
            if (g.homeGoals() < 0 || g.homeGoals() > 30 || g.awayGoals() < 0 || g.awayGoals() > 30) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Scores are whole numbers from 0 to 30.", path);
            }
            String hp = t.isPlayer() ? home.refId : g.homePlayerId();
            String ap = t.isPlayer() ? away.refId : g.awayPlayerId();
            if (hp == null || ap == null) throw ApiException.unprocessable("VALIDATION_FAILED", "Pick who played each game.", path);
            if (!t.isPlayer()) {
                if (!home.roster.contains(hp)) throw ApiException.unprocessable("PLAYER_NOT_ON_ROSTER", "That player isn't on the roster.", path + ".homePlayerId");
                if (!away.roster.contains(ap)) throw ApiException.unprocessable("PLAYER_NOT_ON_ROSTER", "That player isn't on the roster.", path + ".awayPlayerId");
            }
            if (decider) {
                deciders++;
            } else {
                regular++;
                if (!t.isPlayer()) {
                    if (!homeUsed.add(hp)) throw ApiException.unprocessable("PLAYER_USED_TWICE", "Each player can play only one game per match", path + ".homePlayerId");
                    if (!awayUsed.add(ap)) throw ApiException.unprocessable("PLAYER_USED_TWICE", "Each player can play only one game per match", path + ".awayPlayerId");
                }
            }
            int order = decider ? expected + 1 : regular;
            out.add(new Match.Game(order, hp, ap, g.homeGoals(), g.awayGoals(), decider));
        }
        if (regular != expected) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Enter a score for every game", "games");
        }
        if (deciders > 1) throw ApiException.unprocessable("VALIDATION_FAILED", "Only one decider game is allowed.", "games");
        return out;
    }

    private static Map<String, Object> snapshot(Match m) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("status", m.status);
        List<Map<String, Object>> games = new ArrayList<>();
        for (Match.Game g : m.games) {
            Map<String, Object> gm = new LinkedHashMap<>();
            gm.put("order", g.order);
            gm.put("homePlayerId", g.homePlayerId);
            gm.put("awayPlayerId", g.awayPlayerId);
            gm.put("homeGoals", g.homeGoals);
            gm.put("awayGoals", g.awayGoals);
            gm.put("decider", g.decider);
            games.add(gm);
        }
        s.put("games", games);
        if (m.result != null) {
            s.put("homeScore", m.result.homeScore);
            s.put("awayScore", m.result.awayScore);
            s.put("winner", m.result.winner);
            s.put("decidedBy", m.result.decidedBy);
        }
        return s;
    }

    private Dto.ResultResponse response(Match m) {
        Match fresh = matches.findById(m.id).orElse(m);
        List<RatingEvent> evs = ratingEvents.findByMatchId(m.id);
        Set<String> userIds = new HashSet<>();
        Set<String> clanIds = new HashSet<>();
        evs.forEach(e -> (("CLAN".equals(e.subjectType)) ? clanIds : userIds).add(e.subjectId));
        Map<String, User> us = new HashMap<>();
        users.findByIdIn(userIds).forEach(u -> us.put(u.id, u));
        Map<String, Clan> cs = new HashMap<>();
        clans.findByIdIn(clanIds).forEach(c -> cs.put(c.id, c));
        // one change per subject across the match (first before, last after)
        Map<String, double[]> players = new LinkedHashMap<>(), clanCh = new LinkedHashMap<>();
        evs.stream().sorted(Comparator.comparingInt(e -> e.gameOrder)).forEach(e -> {
            Map<String, double[]> target = "CLAN".equals(e.subjectType) ? clanCh : players;
            target.computeIfAbsent(e.subjectId, k -> new double[]{e.before, e.after})[1] = e.after;
        });
        List<Dto.RatingChange> rc = players.entrySet().stream().map(x -> new Dto.RatingChange(x.getKey(),
                us.containsKey(x.getKey()) ? us.get(x.getKey()).displayName : "", x.getValue()[0], x.getValue()[1])).toList();
        List<Dto.ClanRatingChange> cc = clanCh.entrySet().stream().filter(x -> cs.containsKey(x.getKey()))
                .map(x -> new Dto.ClanRatingChange(cs.get(x.getKey()).slug, x.getValue()[0], x.getValue()[1])).toList();
        Match.Result r = fresh.result;
        Dto.MatchResultDto rd = r == null ? null : new Dto.MatchResultDto(r.homeScore, r.awayScore, r.winner, r.winnerEntryId,
                r.decidedBy, r.tieBreakNote, r.homeGoals, r.awayGoals);
        return new Dto.ResultResponse(fresh.id, fresh.status, rd, rc, cc, fresh.versionValue());
    }

    // ---------- walkover ----------

    public record WalkoverRequest(String winner, Long version, String note) {}

    @Transactional
    public Dto.ResultResponse walkover(String matchId, WalkoverRequest req) {
        CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        Tournament t = l.t;
        access.requireManage(t, l.clan);
        if (!"ONGOING".equals(t.status)) throw ApiException.invalidState("The tournament isn't ongoing.");
        if (!"SCHEDULED".equals(m.status)) throw ApiException.invalidState("This match already has a result.");
        if (m.homeEntryId == null || m.awayEntryId == null) throw ApiException.invalidState("Both sides aren't known yet.");
        if (req.version() == null || req.version() != m.versionValue()) throw ApiException.versionConflict();
        boolean homeWins = "HOME".equals(req.winner());
        if (!homeWins && !"AWAY".equals(req.winner())) throw ApiException.validation("Winner must be HOME or AWAY.");

        List<Match> toSet = new ArrayList<>(List.of(m));
        if ("KNOCKOUT".equals(m.stage) && BracketService.legs(t, m) == 2) {
            // a walkover settles the whole tie
            brackets.tie(t.id, m.bracketSlot).stream().filter(x -> !x.id.equals(m.id) && "SCHEDULED".equals(x.status)).forEach(toSet::add);
        }
        String winnerEntry = homeWins ? m.homeEntryId : m.awayEntryId;
        Instant now = Instant.now();
        Match last = m;
        for (Match x : toSet) {
            boolean xHomeWins = winnerEntry.equals(x.homeEntryId);
            Match.Result r = new Match.Result();
            r.homeScore = xHomeWins ? t.walkoverScore.home : t.walkoverScore.away;
            r.awayScore = xHomeWins ? t.walkoverScore.away : t.walkoverScore.home;
            r.homeGoals = r.homeScore;
            r.awayGoals = r.awayScore;
            r.winner = xHomeWins ? "HOME" : "AWAY";
            r.winnerEntryId = winnerEntry;
            r.decidedBy = "WALKOVER";
            r.tieBreakNote = req.note();
            x.result = r;
            x.status = "WALKOVER";
            x.games = new ArrayList<>();
            x.recordedBy = CurrentUser.idOrNull();
            x.recordedAt = now;
            x.playedAt = now;
            setApproval(x);
            matches.save(x);
            if (x.leg >= last.leg) last = x;
        }
        audit.log("WALKOVER_RECORDED", "MATCH", m.id, t.name + " " + views.ctx(t, l.clan).label(m), l.clan.id, null,
                Map.of("winnerEntryId", winnerEntry), req.note());
        for (Match x : toSet) events.publishEvent(new MatchResultRecorded(t.id, x.id, false, now, x == last));
        for (Match x : toSet) {
            if (x.counts()) events.publishEvent(new MatchResultFinalized(t.id, x.id, x.playedAt));
        }
        return response(m);
    }

    // ---------- disputes and approval ----------

    public record DisputeRequest(String reason) {}

    @Transactional
    public Dto.MatchDto dispute(String matchId, DisputeRequest req) {
        String uid = CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        if (!m.hasResult() || "BYE".equals(m.status)) throw ApiException.invalidState("There's no result to dispute.");
        if (!"PENDING".equals(m.approval)) throw ApiException.invalidState("This result can't be disputed now.");
        if (m.dispute != null && m.dispute.settledAt != null) {
            throw ApiException.invalidState("The host already settled a dispute on this result.");
        }
        Entry home = entries.findById(m.homeEntryId).orElse(null), away = entries.findById(m.awayEntryId).orElse(null);
        if (!(access.managesEntry(home) || access.managesEntry(away)) || uid.equals(m.recordedBy)) {
            throw ApiException.forbidden("Only the other side's captains or admins can dispute this result.");
        }
        String reason = req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Explain the dispute (up to 500 characters).", "reason");
        }
        m.approval = "DISPUTED";
        Match.Dispute d = new Match.Dispute();
        d.by = uid;
        d.reason = reason;
        d.at = Instant.now();
        m.dispute = d;
        matches.save(m);
        audit.log("RESULT_DISPUTED", "MATCH", m.id, l.t.name, l.clan.id, null, null, reason);
        // the host settles disputes; the super admin is told so they hold off approving
        Set<String> hosts = hostRecipients(l);
        hosts.remove(uid);
        notifications.notify(hosts, "RESULT_DISPUTED", "A result in " + l.t.name + " was disputed. Settle it on the match page.",
                matchLink(l, m), Map.of("matchId", m.id));
        Set<String> admins = new HashSet<>();
        users.findByGlobalRole("SUPER_ADMIN").forEach(u -> admins.add(u.id));
        admins.removeAll(hosts);
        admins.remove(uid);
        notifications.notify(admins, "RESULT_DISPUTED", "A result in " + l.t.name + " was disputed",
                "/admin/results", Map.of("matchId", m.id));
        return get(m.id);
    }

    public record SettleRequest(Long version, String note) {}

    /**
     * The host keeps a disputed result as recorded. To correct it instead, the host edits the result
     * (PUT /result with an editReason), which settles the dispute as CORRECTED. Either way the result goes back
     * to PENDING for the super admin.
     */
    @Transactional
    public Dto.MatchDto settle(String matchId, SettleRequest req) {
        CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        access.requireManage(l.t, l.clan);
        if (!"DISPUTED".equals(m.approval) || m.dispute == null) throw ApiException.invalidState("There's no open dispute on this result.");
        if (req.version() == null || req.version() != m.versionValue()) throw ApiException.versionConflict();
        String note = req.note() == null ? "" : req.note().trim();
        if (note.isEmpty() || note.length() > 500) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Explain the decision (up to 500 characters).", "note");
        }
        m.approval = "PENDING";
        m.dispute.settledBy = CurrentUser.idOrNull();
        m.dispute.settledAt = Instant.now();
        m.dispute.settlement = "KEPT";
        m.dispute.settlementNote = note;
        matches.save(m);
        String label = l.t.name + " " + views.ctx(l.t, l.clan).label(m);
        audit.log("DISPUTE_SETTLED", "MATCH", m.id, label, l.clan.id, null, Map.of("settlement", "KEPT"), note);
        notifySettled(l, m, label);
        return get(m.id);
    }

    private void notifySettled(Loaded l, Match m, String label) {
        Set<String> to = new HashSet<>();
        if (m.dispute != null && m.dispute.by != null) to.add(m.dispute.by);
        if (m.recordedBy != null) to.add(m.recordedBy);
        to.remove(CurrentUser.idOrNull());
        notifications.notify(to, "DISPUTE_SETTLED", "The host settled the dispute on " + label, matchLink(l, m),
                Map.of("matchId", m.id));
        Set<String> admins = new HashSet<>();
        users.findByGlobalRole("SUPER_ADMIN").forEach(u -> admins.add(u.id));
        admins.remove(CurrentUser.idOrNull());
        admins.removeAll(to);
        notifications.notify(admins, "DISPUTE_SETTLED", "Dispute settled on " + label + "; it's ready for approval",
                "/admin/results", Map.of("matchId", m.id));
    }

    private Set<String> hostRecipients(Loaded l) {
        Set<String> out = new HashSet<>(l.t.hostIds);
        if (l.clan != null && l.clan.ownerId != null) out.add(l.clan.ownerId);
        return out;
    }

    private static String matchLink(Loaded l, Match m) {
        return TournamentProgress.link(l.t, l.clan) + "/matches/" + m.id + "/result";
    }

    public record ApproveRequest(Long version) {}

    @Transactional
    public Dto.MatchDto approve(String matchId, ApproveRequest req) {
        CurrentUser.requireSuperAdmin();
        Loaded l = load(matchId);
        Match m = l.m;
        if (!m.hasResult() || "BYE".equals(m.status) || m.result == null) throw ApiException.invalidState("There's no result to approve.");
        if ("DISPUTED".equals(m.approval)) throw ApiException.invalidState("This result is disputed. The tournament host must settle it first.");
        if (!"PENDING".equals(m.approval)) throw ApiException.invalidState("Only pending results can be approved.");
        if (req != null && req.version() != null && req.version() != m.versionValue()) throw ApiException.versionConflict();
        m.approval = "APPROVED";
        m.approvedBy = CurrentUser.idOrNull();
        m.approvedAt = Instant.now();
        matches.save(m);
        audit.log("RESULT_APPROVED", "MATCH", m.id, l.t.name, l.clan.id, null, null,
                m.dispute == null ? null : "Dispute: " + m.dispute.reason);
        events.publishEvent(new MatchResultFinalized(l.t.id, m.id, m.playedAt));
        return get(m.id);
    }

    // ---------- void ----------

    /** {@code advance} (HOME or AWAY) is required for knockout ties: that side moves on. */
    public record VoidRequest(Long version, String reason, String advance) {}

    @Transactional
    public Dto.MatchDto voidMatch(String matchId, VoidRequest req) {
        CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        access.requireManage(l.t, l.clan);
        if (!"ONGOING".equals(l.t.status)) throw ApiException.invalidState("Matches can only be voided while the tournament is ongoing.");
        if ("BYE".equals(m.status) || "VOID".equals(m.status)) throw ApiException.invalidState("This match can't be voided.");
        if (req.version() == null || req.version() != m.versionValue()) throw ApiException.versionConflict();
        String reason = req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Say why the match is void (up to 500 characters).", "reason");
        }
        String advance = null;
        if ("KNOCKOUT".equals(m.stage)) {
            if (m.homeEntryId == null || m.awayEntryId == null) throw ApiException.invalidState("Both sides aren't known yet.");
            if (!"HOME".equals(req.advance()) && !"AWAY".equals(req.advance())) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Pick which side goes through.", "advance");
            }
            advance = "HOME".equals(req.advance()) ? m.homeEntryId : m.awayEntryId;
            if (brackets.nextRoundPlayed(m) && !CurrentUser.superAdmin()) {
                throw ApiException.conflict("NEXT_ROUND_PLAYED", "The next round already has a result. Only the super admin can void this tie.");
            }
        }
        voidInternal(l, m, reason, advance);
        return get(m.id);
    }

    /**
     * Marks a match VOID: no games, no result, counted nowhere. A knockout tie is voided as a whole (all legs) and
     * {@code advanceEntryId} moves on, carried as a VOID result on the deciding leg so the bracket can place it.
     */
    private void voidInternal(Loaded l, Match m, String reason, String advanceEntryId) {
        Tournament t = l.t;
        List<Match> toVoid = "KNOCKOUT".equals(m.stage) ? brackets.tie(t.id, m.bracketSlot) : List.of(m);
        Match deciding = BracketService.deciding(new ArrayList<>(toVoid));
        Instant now = Instant.now();
        List<Match> finalize = new ArrayList<>();
        for (Match x : toVoid) {
            if ("BYE".equals(x.status)) continue;
            Map<String, Object> before = x.hasResult() ? snapshot(x) : null;
            x.status = "VOID";
            x.games = new ArrayList<>();
            x.result = null;
            x.approval = null;
            x.approvedBy = null;
            x.approvedAt = null;
            x.dispute = null;
            Match.VoidInfo v = new Match.VoidInfo();
            v.by = CurrentUser.idOrNull();
            v.reason = reason;
            v.at = now;
            x.voided = v;
            if (advanceEntryId != null && x == deciding) {
                Match.Result r = new Match.Result();
                r.winner = advanceEntryId.equals(x.homeEntryId) ? "HOME" : "AWAY";
                r.winnerEntryId = advanceEntryId;
                r.decidedBy = "VOID";
                r.tieBreakNote = reason;
                x.result = r;
            }
            matches.save(x);
            audit.log("MATCH_VOIDED", "MATCH", x.id, t.name + " " + views.ctx(t, l.clan).label(x), l.clan.id, before,
                    advanceEntryId == null ? null : Map.of("advances", advanceEntryId), reason);
            // playedAt stays on the match so Elo replays from the right point; nothing counts from it any more
            finalize.add(x);
        }
        if (advanceEntryId != null && deciding != null) brackets.place(t, deciding);
        for (Match x : finalize) events.publishEvent(new MatchResultFinalized(t.id, x.id, x.playedAt));

        Set<String> to = new HashSet<>();
        for (String eid : new String[]{m.homeEntryId, m.awayEntryId}) {
            if (eid != null) entries.findById(eid).ifPresent(e -> to.addAll(access.entryManagers(e)));
        }
        to.remove(CurrentUser.idOrNull());
        notifications.notify(to, "MATCH_VOIDED", t.name + " " + views.ctx(t, l.clan).label(m) + " was voided: " + reason,
                TournamentProgress.link(t, l.clan), Map.of("matchId", m.id));
    }

    // ---------- retiring an entry mid-tournament ----------

    public record RetireRequest(String reason) {}

    /**
     * An entry leaves an ongoing tournament: its remaining league/group matches are voided (results already played
     * stand) and its open knockout tie is voided with the opponent going through. A knockout tie whose opponent
     * isn't known yet stays open; the host voids it once the opponent arrives.
     */
    @Transactional
    public void retire(String tournamentId, String entryId, RetireRequest req) {
        CurrentUser.requireId();
        Tournament t = access.load(tournamentId);
        Clan clan = access.hostClan(t);
        access.requireManage(t, clan);
        if (!"ONGOING".equals(t.status)) throw ApiException.invalidState("Entries can only retire while the tournament is ongoing.");
        Entry e = entries.findById(entryId == null ? "" : entryId).filter(x -> t.id.equals(x.tournamentId))
                .orElseThrow(() -> ApiException.notFound("Entry"));
        if (!"ACCEPTED".equals(e.status)) throw ApiException.invalidState("Only entries still in the tournament can retire.");
        String reason = req == null || req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Say why the entry is leaving (up to 500 characters).", "reason");
        }
        Set<String> doneSlots = new HashSet<>();
        for (Match m : matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id)) {
            if (!"SCHEDULED".equals(m.status) || m.sideOf(e.id) == null) continue;
            Loaded l = new Loaded(m, t, clan);
            if ("KNOCKOUT".equals(m.stage)) {
                if (m.homeEntryId == null || m.awayEntryId == null || !doneSlots.add(m.bracketSlot)) continue;
                String opponent = e.id.equals(m.homeEntryId) ? m.awayEntryId : m.homeEntryId;
                voidInternal(l, m, "Retired: " + reason, opponent);
            } else {
                voidInternal(l, m, "Retired: " + reason, null);
            }
        }
        Entry fresh = entries.findById(e.id).orElse(e);
        fresh.status = "WITHDRAWN";
        entries.save(fresh);
        audit.log("ENTRY_RETIRED", "ENTRY", e.id, t.name + ": " + e.displayName, clan.id, null, null, reason);
    }

    // ---------- scheduling ----------

    /** {@code scheduledAt} null clears the agreed kick-off time. */
    public record ScheduleRequest(Long version, Instant scheduledAt) {}

    @Transactional
    public Dto.MatchDto schedule(String matchId, ScheduleRequest req) {
        String uid = CurrentUser.requireId();
        Loaded l = load(matchId);
        Match m = l.m;
        Tournament t = l.t;
        if (!"ONGOING".equals(t.status) || !"SCHEDULED".equals(m.status)) throw ApiException.invalidState("This match can't be scheduled now.");
        if (m.homeEntryId == null || m.awayEntryId == null) throw ApiException.invalidState("Both sides aren't known yet.");
        Entry home = entries.findById(m.homeEntryId).orElseThrow(() -> ApiException.notFound("Entry"));
        Entry away = entries.findById(m.awayEntryId).orElseThrow(() -> ApiException.notFound("Entry"));
        boolean host = access.canManage(t, l.clan);
        boolean managesHome = access.managesEntry(home), managesAway = access.managesEntry(away);
        if (!host && !managesHome && !managesAway) throw ApiException.forbidden("Only either side's captains or admins, or the host, can set the kick-off time.");
        if (req.version() == null || req.version() != m.versionValue()) throw ApiException.versionConflict();
        Instant at = req.scheduledAt();
        if (at != null) {
            if (at.isBefore(Instant.now())) throw ApiException.unprocessable("VALIDATION_FAILED", "Pick a time in the future.", "scheduledAt");
            if (at.isAfter(Instant.now().plus(java.time.Duration.ofDays(365)))) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Pick a time within the next year.", "scheduledAt");
            }
        }
        m.scheduledAt = at;
        m.scheduledBy = at == null ? null : uid;
        m.kickoffReminderSent = false;
        matches.save(m);

        String label = t.name + " " + views.ctx(t, l.clan).label(m);
        Set<String> to = new HashSet<>(access.entryManagers(home));
        to.addAll(access.entryManagers(away));
        to.remove(uid);
        Map<String, Object> payload = new HashMap<>();
        payload.put("matchId", m.id);
        if (at != null) payload.put("scheduledAt", at.toString());
        notifications.notify(to, "MATCH_SCHEDULED",
                at == null ? "Kick-off time cleared for " + label : "Kick-off time set for " + label,
                matchLink(l, m), payload);
        return get(m.id);
    }
}
