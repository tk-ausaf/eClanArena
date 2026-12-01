package com.clanarena.results;

import com.clanarena.admin.AuditService;
import com.clanarena.auth.CurrentUser;
import com.clanarena.clan.Clan;
import com.clanarena.common.ApiException;
import com.clanarena.common.Dto;
import com.clanarena.common.Repos;
import com.clanarena.membership.ClanAccess;
import com.clanarena.notification.NotificationService;
import com.clanarena.ratings.RatingEvent;
import com.clanarena.tournament.Entry;
import com.clanarena.tournament.Tournament;
import com.clanarena.tournament.TournamentAccess;
import com.clanarena.tournament.TournamentProgress;
import com.clanarena.tournament.TournamentViews;
import com.clanarena.user.User;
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
        m.games = games;
        m.result = result;
        m.status = "COMPLETED";
        m.recordedBy = CurrentUser.idOrNull();
        m.recordedAt = Instant.now();
        if (m.playedAt == null) m.playedAt = m.recordedAt;
        m.approval = CurrentUser.superAdmin() ? "APPROVED" : "PENDING";
        if (edit) m.dispute = null;
        matches.save(m);

        String label = t.name + " " + views.ctx(t, clan).label(m);
        if (edit) {
            audit.log("RESULT_EDITED", "MATCH", m.id, label, clan.id, before, snapshot(m), req.editReason().trim());
        } else {
            audit.log("RESULT_RECORDED", "MATCH", m.id, label, clan.id, null, snapshot(m), null);
        }
        events.publishEvent(new MatchResultRecorded(t.id, m.id, edit, replayFrom == null ? m.playedAt : replayFrom, true));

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
                matches.save(leg2);
                events.publishEvent(new MatchResultRecorded(t.id, leg2.id, true, leg2.playedAt, false));
            }
        }
        return response(m);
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
            x.approval = CurrentUser.superAdmin() ? "APPROVED" : "PENDING";
            matches.save(x);
            if (x.leg >= last.leg) last = x;
        }
        audit.log("WALKOVER_RECORDED", "MATCH", m.id, t.name + " " + views.ctx(t, l.clan).label(m), l.clan.id, null,
                Map.of("winnerEntryId", winnerEntry), req.note());
        for (Match x : toSet) events.publishEvent(new MatchResultRecorded(t.id, x.id, false, now, x == last));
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
        Set<String> notify = new HashSet<>(l.t.hostIds);
        users.findByGlobalRole("SUPER_ADMIN").forEach(u -> notify.add(u.id));
        notifications.notify(notify, "RESULT_DISPUTED", "A result in " + l.t.name + " was disputed",
                "/admin/results", Map.of("matchId", m.id));
        return get(m.id);
    }

    @Transactional
    public Dto.MatchDto approve(String matchId) {
        CurrentUser.requireSuperAdmin();
        Loaded l = load(matchId);
        Match m = l.m;
        if (!m.hasResult() || "BYE".equals(m.status)) throw ApiException.invalidState("There's no result to approve.");
        m.approval = "APPROVED";
        m.approvedBy = CurrentUser.idOrNull();
        m.approvedAt = Instant.now();
        matches.save(m);
        audit.log("RESULT_APPROVED", "MATCH", m.id, l.t.name, l.clan.id, null, null,
                m.dispute == null ? null : "Dispute: " + m.dispute.reason);
        return get(m.id);
    }
}
