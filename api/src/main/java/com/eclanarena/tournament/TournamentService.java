package com.eclanarena.tournament;

import com.eclanarena.admin.AuditService;
import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.config.AppProperties;
import com.eclanarena.fixtures.FixtureService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.Membership;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.results.BracketService;
import com.eclanarena.results.Match;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.user.User;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Tournament configuration, lifecycle and entries. */
@Service
public class TournamentService {
    private static final Set<String> TYPES = Set.of("PLAYER", "CLAN", "SUBTEAM");
    private static final Set<String> STRUCTURES = Set.of("KNOCKOUT", "LEAGUE", "GROUPS_THEN_KNOCKOUT");
    private static final Set<String> POLICIES = Set.of("CLAN_ONLY", "OPEN", "INVITE_ONLY");
    private static final Set<String> LIVE_ENTRY = Set.of("PENDING", "ACCEPTED");

    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    private final Repos.MatchRepo matches;
    private final Repos.ClanRepo clans;
    private final Repos.SubteamRepo subteams;
    private final Repos.UserRepo users;
    private final Repos.MembershipRepo memberships;
    private final ClanAccess clanAccess;
    private final TournamentAccess access;
    private final TournamentViews views;
    private final FixtureService fixtures;
    private final BracketService brackets;
    private final NotificationService notifications;
    private final AuditService audit;
    private final MongoTemplate mongo;
    private final AppProperties props;

    public TournamentService(Repos.TournamentRepo tournaments, Repos.EntryRepo entries, Repos.MatchRepo matches,
                             Repos.ClanRepo clans, Repos.SubteamRepo subteams, Repos.UserRepo users,
                             Repos.MembershipRepo memberships, ClanAccess clanAccess, TournamentAccess access,
                             TournamentViews views, FixtureService fixtures, BracketService brackets,
                             NotificationService notifications, AuditService audit, MongoTemplate mongo,
                             AppProperties props) {
        this.tournaments = tournaments;
        this.entries = entries;
        this.matches = matches;
        this.clans = clans;
        this.subteams = subteams;
        this.users = users;
        this.memberships = memberships;
        this.clanAccess = clanAccess;
        this.access = access;
        this.views = views;
        this.fixtures = fixtures;
        this.brackets = brackets;
        this.notifications = notifications;
        this.audit = audit;
        this.mongo = mongo;
        this.props = props;
    }

    // ---------- reading ----------

    public List<Dto.TournamentSummary> listForClan(String slug, String status) {
        Clan clan = clanAccess.clanBySlug(slug);
        boolean host = clanAccess.callerCanHost(clan);
        Set<String> wanted = parseStatus(status);
        List<Dto.TournamentSummary> out = new ArrayList<>();
        for (Tournament t : tournaments.findByHostClanIdOrderByCreatedAtDesc(clan.id)) {
            if ("DRAFT".equals(t.status) && !(host || access.canManage(t, clan))) continue;
            if (wanted != null && !wanted.contains(t.status)) continue;
            long count = entries.countByTournamentIdAndStatusIn(t.id, Set.of("PENDING", "ACCEPTED", "ELIMINATED"));
            out.add(views.summary(t, clan, count, canEnter(t, clan)));
        }
        return out;
    }

    private static Set<String> parseStatus(String status) {
        if (status == null || status.isBlank() || "all".equalsIgnoreCase(status)) return null;
        if ("active".equalsIgnoreCase(status)) return Set.of("DRAFT", "REGISTRATION", "LOCKED", "ONGOING");
        Set<String> out = new HashSet<>();
        for (String s : status.split(",")) out.add(s.trim().toUpperCase());
        return out;
    }

    public Dto.TournamentDto getBySlug(String clanSlug, String tSlug) {
        Clan clan = clanAccess.clanBySlug(clanSlug);
        Tournament t = tournaments.findByHostClanIdAndSlug(clan.id, tSlug).orElseThrow(() -> ApiException.notFound("Tournament"));
        return get(t.id);
    }

    public Dto.TournamentDto get(String id) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        return views.full(views.ctx(t, clan), canEnter(t, clan));
    }

    /** Whether the caller has something they could still enter (drives the Enter button). */
    public Boolean canEnter(Tournament t, Clan clan) {
        if (CurrentUser.id().isEmpty() || !"REGISTRATION".equals(t.status)) return CurrentUser.id().isEmpty() ? null : false;
        return entryOptions(t, clan).stream().anyMatch(o -> !o.alreadyEntered());
    }

    // ---------- create / update ----------

    public record MatchFormatInput(Integer starters, Integer subs, String decideBy, String tieBreak, Integer legs) {}

    public record InviteInput(String type, String refId) {}

    public record TournamentInput(String name, String slug, String description, String participantType, String structure,
                                  String entryPolicy, List<InviteInput> invited, Integer maxEntries,
                                  MatchFormatInput matchFormat, Tournament.Points points, Tournament.Groups groups,
                                  Boolean doubleRoundRobin, Boolean rated, List<String> coHostIds,
                                  Instant registrationClosesAt, Instant startsAt, Integer roundIntervalDays, Long version) {}

    @Transactional
    public Dto.CreatedTournament create(String clanSlug, TournamentInput in) {
        Clan clan = clanAccess.clanBySlug(clanSlug);
        clanAccess.requireHost(clan);
        Tournament t = new Tournament();
        t.hostClanId = clan.id;
        t.createdBy = CurrentUser.requireId();
        t.createdAt = Instant.now();
        t.hostIds = new ArrayList<>(List.of(t.createdBy));
        apply(t, clan, in, true);
        String slug = in.slug() == null || in.slug().isBlank() ? Slugs.slugify(t.name) : in.slug().trim().toLowerCase();
        Slugs.requireValidSlug(slug);
        if (tournaments.existsByHostClanIdAndSlug(clan.id, slug)) {
            if (in.slug() != null && !in.slug().isBlank()) throw ApiException.conflict("SLUG_TAKEN", "That tournament address is taken.");
            String base = slug;
            int n = 2;
            while (tournaments.existsByHostClanIdAndSlug(clan.id, slug)) slug = base + "-" + n++;
        }
        t.slug = slug;
        tournaments.save(t);
        return new Dto.CreatedTournament(t.id, t.status, props.baseUrl() + "/" + clan.slug + "/tournaments/" + t.slug,
                t.versionValue());
    }

    @Transactional
    public Dto.TournamentDto update(String id, TournamentInput in) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        access.requireManage(t, clan);
        if (in.version() == null || in.version() != t.versionValue()) throw ApiException.versionConflict();
        if (!Set.of("DRAFT", "REGISTRATION").contains(t.status)) throw ApiException.invalidState("Settings are locked once fixtures exist.");
        if (!"DRAFT".equals(t.status) && in.participantType() != null && !in.participantType().equals(t.participantType)) {
            throw ApiException.invalidState("Participant type can only change while the tournament is a draft.");
        }
        Set<String> invitedBefore = new HashSet<>();
        t.invited.forEach(i -> invitedBefore.add(i.type + ":" + i.refId));
        apply(t, clan, in, false);
        long live = entries.countByTournamentIdAndStatusIn(t.id, LIVE_ENTRY);
        if (t.maxEntries < live) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Max entries can't be below the " + live + " entries already in.", "maxEntries");
        }
        tournaments.save(t);
        if ("REGISTRATION".equals(t.status)) {
            // drafts notify everyone on publish; once registration is open only newly added invitees hear about it
            notifyInvites(t, clan, t.invited.stream().filter(i -> !invitedBefore.contains(i.type + ":" + i.refId)).toList());
        }
        return views.full(views.ctx(t, clan), canEnter(t, clan));
    }

    private void apply(Tournament t, Clan clan, TournamentInput in, boolean creating) {
        if (creating || in.name() != null) {
            String name = in.name() == null ? "" : in.name().trim();
            if (name.length() < 3 || name.length() > 60) throw ApiException.unprocessable("VALIDATION_FAILED", "Name is 3-60 characters.", "name");
            t.name = name;
        }
        if (in.description() != null) {
            if (in.description().length() > 2000) throw ApiException.unprocessable("VALIDATION_FAILED", "Description is too long.", "description");
            t.description = in.description().isBlank() ? null : in.description().trim();
        }
        if (creating || in.participantType() != null) t.participantType = oneOf(in.participantType(), TYPES, "participantType");
        if (creating || in.structure() != null) t.structure = oneOf(in.structure(), STRUCTURES, "structure");
        if (creating || in.entryPolicy() != null) t.entryPolicy = oneOf(in.entryPolicy(), POLICIES, "entryPolicy");
        if (creating || in.maxEntries() != null) {
            int max = in.maxEntries() == null ? 0 : in.maxEntries();
            if (max < 2 || max > 128) throw ApiException.unprocessable("VALIDATION_FAILED", "Max entries is 2-128.", "maxEntries");
            t.maxEntries = max;
        }
        if (in.matchFormat() != null || creating) {
            MatchFormatInput f = in.matchFormat() == null ? new MatchFormatInput(null, null, null, null, null) : in.matchFormat();
            Tournament.MatchFormat mf = new Tournament.MatchFormat();
            mf.starters = f.starters() == null ? 3 : f.starters();
            mf.subs = f.subs() == null ? 2 : f.subs();
            mf.decideBy = f.decideBy() == null ? "GAMES_WON" : oneOf(f.decideBy(), Set.of("GAMES_WON", "GOAL_AGGREGATE"), "matchFormat.decideBy");
            mf.tieBreak = f.tieBreak() == null ? "GOAL_AGGREGATE"
                    : oneOf(f.tieBreak(), Set.of("GOAL_AGGREGATE", "DECIDER_GAME", "HOST_DECIDES"), "matchFormat.tieBreak");
            mf.legs = f.legs() == null ? 1 : f.legs();
            if (mf.starters < 1 || mf.starters > 5) throw ApiException.unprocessable("VALIDATION_FAILED", "Starters are 1-5.", "matchFormat.starters");
            if (mf.subs < 0 || mf.subs > 3) throw ApiException.unprocessable("VALIDATION_FAILED", "Subs are 0-3.", "matchFormat.subs");
            if (mf.legs != 1 && mf.legs != 2) throw ApiException.unprocessable("VALIDATION_FAILED", "Legs are 1 or 2.", "matchFormat.legs");
            t.matchFormat = mf;
        }
        if (t.isPlayer()) {
            t.matchFormat.starters = 1;
            t.matchFormat.subs = 0;
        }
        t.matchFormat.games = t.matchFormat.starters;
        if (in.points() != null) {
            if (in.points().win < 0 || in.points().draw < 0 || in.points().loss < 0 || in.points().win > 10) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Points must be 0-10.", "points");
            }
            t.points = in.points();
        }
        if ("GROUPS_THEN_KNOCKOUT".equals(t.structure)) {
            Tournament.Groups g = in.groups() != null ? in.groups() : t.groups;
            if (g == null || g.count < 2 || g.count > 16 || g.advancePerGroup < 1 || g.advancePerGroup > 4) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Set 2-16 groups with 1-4 advancing per group.", "groups");
            }
            if (g.count * 2 > t.maxEntries) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Each group needs at least two entries; raise max entries.", "groups");
            }
            t.groups = g;
        } else {
            t.groups = null;
        }
        if (in.doubleRoundRobin() != null) t.doubleRoundRobin = in.doubleRoundRobin();
        if (in.rated() != null) {
            if (in.rated() != t.rated && !access.canSetRated(clan)) {
                if (in.rated()) throw ApiException.forbidden("Only the clan owner can make a tournament rated.");
            } else {
                t.rated = in.rated();
            }
        }
        if (in.registrationClosesAt() != null) t.registrationClosesAt = in.registrationClosesAt();
        if (in.startsAt() != null) t.startsAt = in.startsAt();
        if (in.roundIntervalDays() != null) {
            if (in.roundIntervalDays() < 1 || in.roundIntervalDays() > 60) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Days per round is 1-60.", "roundIntervalDays");
            }
            t.roundIntervalDays = in.roundIntervalDays();
        }
        if (in.coHostIds() != null) {
            List<String> hosts = new ArrayList<>();
            hosts.add(t.createdBy);
            for (String h : in.coHostIds()) {
                if (h == null || hosts.contains(h)) continue;
                if (!clanAccess.isMember(clan, h)) throw ApiException.unprocessable("VALIDATION_FAILED", "Co-hosts must be clan members.", "coHostIds");
                hosts.add(h);
            }
            t.hostIds = hosts;
        }
        if (in.invited() != null) {
            if (in.invited().size() > 256) throw ApiException.unprocessable("VALIDATION_FAILED", "Too many invites.", "invited");
            List<Tournament.Invite> inv = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (int n = 0; n < in.invited().size(); n++) {
                InviteInput i = in.invited().get(n);
                if (i == null || i.refId() == null || !seen.add(i.refId())) continue;
                String type = i.type() == null ? t.participantType : i.type();
                if (!type.equals(t.participantType)) throw ApiException.unprocessable("VALIDATION_FAILED", "Invites must match the participant type.", "invited");
                // invites may name players, clans or subteams from any clan, but they must exist and be active
                if (!inviteTargetExists(type, i.refId())) {
                    throw ApiException.unprocessable("VALIDATION_FAILED", "An invited " + type.toLowerCase() + " no longer exists.", "invited[" + n + "]");
                }
                inv.add(new Tournament.Invite(type, i.refId()));
            }
            t.invited = inv;
        }
    }

    private boolean inviteTargetExists(String type, String refId) {
        return switch (type) {
            case "PLAYER" -> users.findById(refId).map(u -> "ACTIVE".equals(u.status)).orElse(false);
            case "CLAN" -> clans.findById(refId).map(Clan::active).orElse(false);
            case "SUBTEAM" -> subteams.findById(refId)
                    .flatMap(st -> clans.findById(st.clanId)).map(Clan::active).orElse(false);
            default -> false;
        };
    }

    private static String oneOf(String v, Set<String> allowed, String path) {
        if (v == null || !allowed.contains(v)) throw ApiException.unprocessable("VALIDATION_FAILED", "Invalid value.", path);
        return v;
    }

    public record VersionBody(Long version, Boolean dryRun) {}

    @Transactional
    public Dto.TournamentDto publish(String id, VersionBody body) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        access.requireManage(t, clan);
        if (body != null && body.version() != null && body.version() != t.versionValue()) throw ApiException.versionConflict();
        if (!"DRAFT".equals(t.status)) throw ApiException.invalidState("Only drafts can be published.");
        t.status = "REGISTRATION";
        tournaments.save(t);
        notifyInvites(t, clan, t.invited);
        return get(t.id);
    }

    private void notifyInvites(Tournament t, Clan clan, List<Tournament.Invite> invites) {
        String link = TournamentProgress.link(t, clan);
        for (Tournament.Invite inv : invites) {
            List<String> to = switch (inv.type) {
                case "PLAYER" -> List.of(inv.refId);
                case "CLAN" -> clans.findById(inv.refId).map(this::clanManagers).orElse(List.of());
                case "SUBTEAM" -> subteams.findById(inv.refId).map(st -> st.captainIds).orElse(List.of());
                default -> List.of();
            };
            notifications.notify(to, "TOURNAMENT_INVITE", "You're invited to " + t.name + " by " + clan.name, link,
                    Map.of("tournamentId", t.id));
        }
    }

    private List<String> clanManagers(Clan c) {
        Set<String> out = new LinkedHashSet<>();
        if (c.ownerId != null) out.add(c.ownerId);
        memberships.findByClanIdAndStatus(c.id, "ACTIVE").stream().filter(m -> m.has("ADMIN")).forEach(m -> out.add(m.userId));
        return new ArrayList<>(out);
    }

    @Transactional
    public Dto.TournamentDto cancel(String id, VersionBody body) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        access.requireManage(t, clan);
        if (body != null && body.version() != null && body.version() != t.versionValue()) throw ApiException.versionConflict();
        if (Set.of("COMPLETED", "CANCELLED").contains(t.status)) throw ApiException.invalidState("This tournament is already finished.");
        t.status = "CANCELLED";
        tournaments.save(t);
        audit.log("TOURNAMENT_CANCELLED", "TOURNAMENT", t.id, t.name, clan.id, null, null, null);
        return get(t.id);
    }

    // ---------- entries ----------

    public List<Dto.EntryDto> listEntries(String id) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        TournamentViews.Ctx c = views.ctx(t, clan);
        return c.entryById.values().stream()
                .filter(e -> c.canManage || c.manages(e) || e.accepted())
                .sorted(entryOrder())
                .map(e -> views.entry(c, e, true)).toList();
    }

    static Comparator<Entry> entryOrder() {
        return Comparator.comparing((Entry e) -> e.seed == null ? Integer.MAX_VALUE : e.seed)
                .thenComparing(e -> e.createdAt == null ? Instant.EPOCH : e.createdAt);
    }

    public List<Dto.EntryOption> entryOptions(String id) {
        Tournament t = access.load(id);
        return entryOptions(t, access.hostClan(t));
    }

    List<Dto.EntryOption> entryOptions(Tournament t, Clan host) {
        String uid = CurrentUser.idOrNull();
        if (uid == null) return List.of();
        Set<String> entered = new HashSet<>();
        entries.findByTournamentIdAndStatusIn(t.id, Set.of("PENDING", "ACCEPTED", "ELIMINATED")).forEach(e -> entered.add(e.refId));
        List<Dto.EntryOption> out = new ArrayList<>();
        switch (t.participantType) {
            case "PLAYER" -> {
                User u = users.findById(uid).orElse(null);
                if (u != null && eligible(t, host, "PLAYER", uid, null)) {
                    out.add(new Dto.EntryOption("PLAYER", uid, u.displayName, u.avatarUrl, entered.contains(uid)));
                }
            }
            case "CLAN" -> {
                for (Membership m : memberships.findByUserIdAndStatusOrderByJoinedAtAsc(uid, "ACTIVE")) {
                    Clan c = clans.findById(m.clanId).orElse(null);
                    if (c == null || !c.active() || !clanAccess.isAdmin(c, uid)) continue;
                    if (eligible(t, host, "CLAN", c.id, c.id)) {
                        out.add(new Dto.EntryOption("CLAN", c.id, c.name, c.logoUrl, entered.contains(c.id)));
                    }
                }
            }
            case "SUBTEAM" -> {
                for (Membership m : memberships.findByUserIdAndStatusOrderByJoinedAtAsc(uid, "ACTIVE")) {
                    Clan c = clans.findById(m.clanId).orElse(null);
                    if (c == null || !c.active()) continue;
                    boolean admin = clanAccess.isAdmin(c, uid);
                    for (Subteam st : subteams.findByClanIdOrderByNameAsc(c.id)) {
                        if (!(admin || st.captainIds.contains(uid))) continue;
                        if (eligible(t, host, "SUBTEAM", st.id, c.id)) {
                            out.add(new Dto.EntryOption("SUBTEAM", st.id, st.name + " (" + c.name + ")", c.logoUrl, entered.contains(st.id)));
                        }
                    }
                }
            }
            default -> { }
        }
        return out;
    }

    private boolean eligible(Tournament t, Clan host, String type, String refId, String refClanId) {
        return switch (t.entryPolicy) {
            case "OPEN" -> true;
            case "INVITE_ONLY" -> t.invited.stream().anyMatch(i -> i.type.equals(type) && i.refId.equals(refId));
            case "CLAN_ONLY" -> "PLAYER".equals(type) ? clanAccess.isMember(host, refId) : host.id.equals(refClanId);
            default -> false;
        };
    }

    public record EntryRequest(String type, String refId, List<String> roster) {}

    @Transactional
    public Dto.EntryDto register(String id, EntryRequest req) {
        String uid = CurrentUser.requireId();
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        if (!"REGISTRATION".equals(t.status)) throw ApiException.invalidState("Registration isn't open.");
        if (t.registrationClosesAt != null && t.registrationClosesAt.isBefore(Instant.now())) {
            throw ApiException.invalidState("Registration has closed.");
        }
        User me = users.findById(uid).orElseThrow(ApiException::unauthenticated);
        if (!me.emailVerified) throw ApiException.conflict("EMAIL_NOT_VERIFIED", "Confirm your email before entering tournaments.");
        String type = req.type() == null ? t.participantType : req.type();
        if (!type.equals(t.participantType)) throw ApiException.validation("This tournament takes " + t.participantType.toLowerCase() + " entries.");
        String refId = "PLAYER".equals(type) ? uid : req.refId();
        if (refId == null) throw ApiException.validation("Choose what to enter.");
        Dto.EntryOption option = entryOptions(t, host).stream().filter(o -> o.refId().equals(refId)).findFirst()
                .orElseThrow(() -> ApiException.forbidden("You can't enter that into this tournament."));
        if (option.alreadyEntered() || entries.findByTournamentIdAndTypeAndRefId(t.id, type, refId)
                .filter(e -> !Set.of("REJECTED", "WITHDRAWN").contains(e.status)).isPresent()) {
            throw ApiException.conflict("ALREADY_ENTERED", "That's already entered.");
        }
        if (entries.countByTournamentIdAndStatusIn(t.id, LIVE_ENTRY) >= t.maxEntries) {
            throw ApiException.conflict("ENTRY_FULL", "This tournament is full.");
        }
        if ("PLAYER".equals(type)) {
            boolean inOther = entries.findByTournamentIdAndStatusIn(t.id, LIVE_ENTRY).stream().anyMatch(e -> e.roster.contains(uid));
            if (inOther) throw ApiException.conflict("PLAYER_IN_TWO_ENTRIES", "You're already in this tournament.");
        }

        Entry e = entries.findByTournamentIdAndTypeAndRefId(t.id, type, refId).orElse(new Entry());
        e.tournamentId = t.id;
        e.type = type;
        e.refId = refId;
        e.displayName = option.name().replaceAll(" \\(.*\\)$", "");
        e.clanId = switch (type) {
            case "CLAN" -> refId;
            case "SUBTEAM" -> subteams.findById(refId).map(st -> st.clanId).orElse(null);
            default -> null;
        };
        e.createdBy = uid;
        e.createdAt = Instant.now();
        e.seed = null;
        e.groupId = null;
        e.rosterLocked = false;
        e.status = "OPEN".equals(t.entryPolicy) ? "PENDING" : "ACCEPTED";
        if ("PLAYER".equals(type)) {
            e.roster = new ArrayList<>(List.of(uid));
        } else {
            List<String> pool = access.rosterPool(e);
            List<String> roster = req.roster() == null ? ("SUBTEAM".equals(type) ? pool : new ArrayList<>()) : req.roster();
            e.roster = validateRoster(roster, pool);
        }
        entries.save(e);
        if ("PENDING".equals(e.status)) {
            List<String> hostsToNotify = new ArrayList<>(t.hostIds);
            notifications.notify(hostsToNotify, "ENTRY_RECEIVED",
                    e.displayName + " wants to enter " + t.name, TournamentProgress.link(t, host) + "/admin",
                    Map.of("tournamentId", t.id, "entryId", e.id));
        }
        return views.entry(views.ctx(t, host), e, true);
    }

    private List<String> validateRoster(List<String> roster, List<String> pool) {
        Set<String> poolSet = new HashSet<>(pool);
        List<String> out = new ArrayList<>(new LinkedHashSet<>(roster));
        for (int i = 0; i < out.size(); i++) {
            if (!poolSet.contains(out.get(i))) {
                throw ApiException.unprocessable("PLAYER_NOT_ON_ROSTER", "Roster players must belong to the clan or subteam.", "roster[" + i + "]");
            }
        }
        if (out.size() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "Rosters are up to 40 players.", "roster");
        return out;
    }

    public record DecisionBody(String decision) {}

    @Transactional
    public Dto.EntryDto decide(String id, String entryId, DecisionBody body) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        access.requireManage(t, host);
        if (!Set.of("REGISTRATION", "DRAFT").contains(t.status)) throw ApiException.invalidState("Entries are locked.");
        Entry e = entries.findById(entryId).filter(x -> x.tournamentId.equals(t.id)).orElseThrow(() -> ApiException.notFound("Entry"));
        boolean accept = "ACCEPT".equals(body.decision());
        if (!accept && !"REJECT".equals(body.decision())) throw ApiException.validation("Decision must be ACCEPT or REJECT.");
        if (accept && !"ACCEPTED".equals(e.status)
                && entries.countByTournamentIdAndStatusIn(t.id, Set.of("ACCEPTED")) >= t.maxEntries) {
            throw ApiException.conflict("ENTRY_FULL", "This tournament is full.");
        }
        e.status = accept ? "ACCEPTED" : "REJECTED";
        entries.save(e);
        notifications.notify(access.entryManagers(e), "ENTRY_DECIDED",
                e.displayName + (accept ? " was accepted into " : " was not accepted into ") + t.name,
                TournamentProgress.link(t, host), Map.of("tournamentId", t.id, "entryId", e.id));
        return views.entry(views.ctx(t, host), e, true);
    }

    public record RosterBody(List<String> roster) {}

    @Transactional
    public Dto.EntryDto setRoster(String id, String entryId, RosterBody body) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        Entry e = entries.findById(entryId).filter(x -> x.tournamentId.equals(t.id)).orElseThrow(() -> ApiException.notFound("Entry"));
        if (!access.managesEntry(e)) throw ApiException.forbidden();
        if ("PLAYER".equals(e.type)) throw ApiException.invalidState("Single player entries have no roster.");
        if (Set.of("COMPLETED", "CANCELLED").contains(t.status)) throw ApiException.invalidState("This tournament is finished.");
        if (e.rosterLocked) throw ApiException.invalidState("Rosters are locked. Ask a host to unlock yours to swap a player.");
        List<String> roster = validateRoster(body.roster() == null ? List.of() : body.roster(), access.rosterPool(e));
        if (Set.of("LOCKED", "ONGOING").contains(t.status)) {
            // one swap after an unlock; also keep players already used in lineups or games
            for (Match m : matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id)) {
                if (!m.hasResult()) continue;
                boolean home = e.id.equals(m.homeEntryId);
                if (!home && !e.id.equals(m.awayEntryId)) continue;
                for (Match.Game g : m.games) {
                    String p = home ? g.homePlayerId : g.awayPlayerId;
                    if (p != null && !roster.contains(p)) roster.add(p);
                }
            }
            String conflict = conflictIn(t, e.id, roster);
            if (conflict != null) throw ApiException.conflict("PLAYER_IN_TWO_ENTRIES", conflict + " is already on another roster in this tournament.");
            e.rosterLocked = true;
        }
        Object before = new ArrayList<>(e.roster);
        e.roster = roster;
        entries.save(e);
        if (Set.of("LOCKED", "ONGOING").contains(t.status)) {
            audit.log("ROSTER_CHANGED", "ENTRY", e.id, e.displayName + " in " + t.name, host.id, before, roster, null);
        }
        return views.entry(views.ctx(t, host), e, true);
    }

    private String conflictIn(Tournament t, String entryId, List<String> roster) {
        for (Entry other : entries.findByTournamentIdAndStatusIn(t.id, Set.of("PENDING", "ACCEPTED", "ELIMINATED"))) {
            if (other.id.equals(entryId)) continue;
            for (String p : roster) {
                if (other.roster.contains(p)) return users.findById(p).map(u -> u.displayName).orElse("A player");
            }
        }
        return null;
    }

    @Transactional
    public Dto.EntryDto unlockRoster(String id, String entryId) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        access.requireManage(t, host);
        Entry e = entries.findById(entryId).filter(x -> x.tournamentId.equals(t.id)).orElseThrow(() -> ApiException.notFound("Entry"));
        e.rosterLocked = false;
        entries.save(e);
        audit.log("ROSTER_UNLOCKED", "ENTRY", e.id, e.displayName + " in " + t.name, host.id, null, null, null);
        return views.entry(views.ctx(t, host), e, true);
    }

    @Transactional
    public void withdraw(String id, String entryId) {
        Tournament t = access.load(id);
        Entry e = entries.findById(entryId).filter(x -> x.tournamentId.equals(t.id)).orElseThrow(() -> ApiException.notFound("Entry"));
        if (!access.managesEntry(e) && !access.canManage(t, access.hostClan(t))) throw ApiException.forbidden();
        if (!Set.of("DRAFT", "REGISTRATION").contains(t.status)) throw ApiException.invalidState("Entries can't be withdrawn after the lock.");
        e.status = "WITHDRAWN";
        entries.save(e);
    }

    public List<Dto.RosterWarning> rosterWarnings(String id) {
        Tournament t = access.load(id);
        return warnings(t);
    }

    List<Dto.RosterWarning> warnings(Tournament t) {
        List<Entry> live = entries.findByTournamentIdAndStatusIn(t.id, LIVE_ENTRY);
        Map<String, List<Entry>> byPlayer = new LinkedHashMap<>();
        for (Entry e : live) for (String p : e.roster) byPlayer.computeIfAbsent(p, k -> new ArrayList<>()).add(e);
        List<Dto.RosterWarning> out = new ArrayList<>();
        Map<String, User> us = new HashMap<>();
        users.findByIdIn(byPlayer.keySet()).forEach(u -> us.put(u.id, u));
        for (var x : byPlayer.entrySet()) {
            if (x.getValue().size() < 2) continue;
            String name = us.containsKey(x.getKey()) ? us.get(x.getKey()).displayName : "A player";
            List<Dto.EntryName> es = x.getValue().stream().map(e -> new Dto.EntryName(e.id, e.displayName)).toList();
            out.add(new Dto.RosterWarning(x.getKey(), name, es, name + " is on " + String.join(" and ",
                    es.stream().map(Dto.EntryName::displayName).toList()) + " rosters. Remove from one."));
        }
        return out;
    }

    public record SeedItem(String entryId, Integer seed) {}

    public record SeedsBody(List<SeedItem> seeds) {}

    @Transactional
    public List<Dto.EntryDto> setSeeds(String id, SeedsBody body) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        access.requireManage(t, host);
        if (!Set.of("DRAFT", "REGISTRATION", "LOCKED").contains(t.status)) throw ApiException.invalidState("Seeds are fixed once fixtures exist.");
        Set<Integer> used = new HashSet<>();
        for (SeedItem s : body.seeds() == null ? List.<SeedItem>of() : body.seeds()) {
            Entry e = entries.findById(s.entryId()).filter(x -> x.tournamentId.equals(t.id)).orElseThrow(() -> ApiException.notFound("Entry"));
            if (s.seed() != null && (s.seed() < 1 || !used.add(s.seed()))) throw ApiException.validation("Seeds must be unique positive numbers.");
            e.seed = s.seed();
            entries.save(e);
        }
        return listEntries(id);
    }

    // ---------- lock and generate ----------

    @Transactional
    public Dto.LockResult lock(String id, VersionBody body) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        access.requireManage(t, host);
        boolean dryRun = body != null && Boolean.TRUE.equals(body.dryRun());
        if (!dryRun && (body == null || body.version() == null || body.version() != t.versionValue())) throw ApiException.versionConflict();
        if (!Set.of("REGISTRATION", "LOCKED").contains(t.status)) throw ApiException.invalidState("Only tournaments in registration can be locked.");

        List<Entry> accepted = new ArrayList<>(entries.findByTournamentIdAndStatusIn(t.id, Set.of("ACCEPTED")));
        if (accepted.size() < 2) throw ApiException.invalidState("At least two accepted entries are needed.");
        Set<String> seenPlayers = new HashSet<>();
        for (Entry e : accepted) {
            for (String p : e.roster) {
                if (!seenPlayers.add(p)) {
                    throw ApiException.conflict("PLAYER_IN_TWO_ENTRIES", "Clear the roster warnings first: a player is on two rosters.");
                }
            }
        }
        if (!t.isPlayer()) {
            for (Entry e : accepted) {
                if (e.roster.size() < t.matchFormat.starters) {
                    throw ApiException.invalidState(e.displayName + " needs at least " + t.matchFormat.starters + " players on its roster.");
                }
            }
        }
        if ("GROUPS_THEN_KNOCKOUT".equals(t.structure) && accepted.size() < t.groups.count * 2) {
            throw ApiException.invalidState("Each group needs at least two entries; you have " + accepted.size() + " for " + t.groups.count + " groups.");
        }
        accepted.sort(entryOrder());
        for (int i = 0; i < accepted.size(); i++) accepted.get(i).seed = i + 1;

        Instant base = t.startsAt != null && t.startsAt.isAfter(Instant.now()) ? t.startsAt : Instant.now();
        FixtureService.Plan plan = fixtures.plan(t, accepted, base);
        Map<String, String> names = new HashMap<>();
        accepted.forEach(e -> names.put(e.id, e.displayName));
        int firstRound = plan.matches().stream().filter(m -> !"BYE".equals(m.status)).mapToInt(m -> m.round).min().orElse(1);
        int rounds = plan.groupRounds() + plan.knockoutRounds();

        if (dryRun) {
            List<Dto.FirstRoundRow> preview = plan.matches().stream()
                    .filter(m -> m.round == firstRound && !"BYE".equals(m.status) && m.leg == 1
                            && ("KNOCKOUT".equals(t.structure) || !"KNOCKOUT".equals(m.stage)))
                    .map(m -> new Dto.FirstRoundRow(null, names.getOrDefault(m.homeEntryId, "TBD"),
                            names.getOrDefault(m.awayEntryId, "TBD"), m.deadline)).toList();
            return new Dto.LockResult(t.status, rounds, plan.matches().size(), preview, true);
        }

        // persist: seeds, groups, roster lock, rejected leftovers, fixtures
        for (Entry e : accepted) {
            e.groupId = plan.groupOf().get(e.id);
            e.rosterLocked = true;
            entries.save(e);
        }
        for (Entry e : entries.findByTournamentIdAndStatusIn(t.id, Set.of("PENDING"))) {
            e.status = "REJECTED";
            entries.save(e);
        }
        matches.saveAll(plan.matches());
        t.groupRounds = plan.groupRounds();
        t.knockoutRounds = plan.knockoutRounds();
        t.totalRounds = rounds;
        t.knockoutGenerated = "KNOCKOUT".equals(t.structure);
        t.status = "ONGOING";
        if (t.startsAt == null) t.startsAt = base;
        tournaments.save(t);
        if ("KNOCKOUT".equals(t.structure)) brackets.advanceByes(t);
        audit.log("TOURNAMENT_LOCKED", "TOURNAMENT", t.id, t.name, host.id, null, Map.of("matches", plan.matches().size()), null);

        Set<String> players = new LinkedHashSet<>();
        accepted.forEach(e -> players.addAll(e.roster));
        notifications.notify(players, "FIXTURES_PUBLISHED", "Fixtures are out for " + t.name,
                TournamentProgress.link(t, host), Map.of("tournamentId", t.id));

        List<Match> saved = matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id);
        List<Dto.FirstRoundRow> first = saved.stream()
                .filter(m -> m.round == firstRound && !"BYE".equals(m.status) && m.leg == 1
                        && ("KNOCKOUT".equals(t.structure) || !"KNOCKOUT".equals(m.stage)))
                .map(m -> new Dto.FirstRoundRow(m.id, names.getOrDefault(m.homeEntryId, "TBD"),
                        names.getOrDefault(m.awayEntryId, "TBD"), m.deadline)).toList();
        return new Dto.LockResult(t.status, rounds, saved.size(), first, false);
    }

    /** Hosts' view: entries, warnings and overdue matches. */
    public Dto.TournamentAdminView adminView(String id) {
        Tournament t = access.load(id);
        Clan host = access.hostClan(t);
        access.requireManage(t, host);
        List<Match> ms = matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id);
        TournamentViews.Ctx c = views.ctx(t, host, ms);
        Instant now = Instant.now();
        List<Dto.MatchDto> overdue = ms.stream()
                .filter(m -> "SCHEDULED".equals(m.status) && m.deadline != null && m.deadline.isBefore(now)
                        && m.homeEntryId != null && m.awayEntryId != null)
                .map(m -> views.match(c, m)).toList();
        List<Dto.EntryDto> es = c.entryById.values().stream().sorted(entryOrder()).map(e -> views.entry(c, e, true)).toList();
        return new Dto.TournamentAdminView(views.full(c, canEnter(t, host)), es, warnings(t), overdue);
    }
}
