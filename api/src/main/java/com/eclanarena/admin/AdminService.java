package com.eclanarena.admin;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.auth.TokenHashes;
import com.eclanarena.clan.Clan;
import com.eclanarena.clan.ClanService;
import com.eclanarena.clan.OwnerInvite;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.common.Views;
import com.eclanarena.config.AppProperties;
import com.eclanarena.media.StorageService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.Membership;
import com.eclanarena.membership.MembershipService;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.ratings.EloService;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentViews;
import com.eclanarena.user.MeService;
import com.eclanarena.user.User;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Super admin: clan registration and status, result approvals, audit log, rating recompute. */
@Service
public class AdminService {
    private final MongoTemplate mongo;
    private final Repos.ClanRepo clans;
    private final Repos.UserRepo users;
    private final Repos.OwnerInviteRepo invites;
    private final Repos.MembershipRepo memberships;
    private final MembershipService membershipService;
    private final ClanAccess access;
    private final StorageService storage;
    private final NotificationService notifications;
    private final AuditService audit;
    private final EloService elo;
    private final TournamentViews tournamentViews;
    private final Views views;
    private final AppProperties props;

    public AdminService(MongoTemplate mongo, Repos.ClanRepo clans, Repos.UserRepo users, Repos.OwnerInviteRepo invites,
                        Repos.MembershipRepo memberships, MembershipService membershipService, ClanAccess access,
                        StorageService storage, NotificationService notifications, AuditService audit, EloService elo,
                        TournamentViews tournamentViews, Views views, AppProperties props) {
        this.mongo = mongo;
        this.clans = clans;
        this.users = users;
        this.invites = invites;
        this.memberships = memberships;
        this.membershipService = membershipService;
        this.access = access;
        this.storage = storage;
        this.notifications = notifications;
        this.audit = audit;
        this.elo = elo;
        this.tournamentViews = tournamentViews;
        this.views = views;
        this.props = props;
    }

    private Clan clan(String id) {
        return clans.findById(id == null ? "" : id).orElseThrow(() -> ApiException.notFound("Clan"));
    }

    public Dto.AdminClan adminClan(Clan c) {
        Dto.UserLite owner = c.ownerId == null ? null : users.findById(c.ownerId).map(Views::userLite).orElse(null);
        boolean pending = c.ownerId == null && invites.findFirstByClanId(c.id).isPresent();
        return new Dto.AdminClan(c.id, c.slug, c.name, Views.theme(c.theme), owner, pending, c.memberCount, c.status, c.createdAt);
    }

    public PageResponse<Dto.AdminClan> list(String q, Integer page, Integer size) {
        CurrentUser.requireSuperAdmin();
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Query query = new Query();
        if (q != null && !q.isBlank()) {
            String rx = Pattern.quote(q.trim());
            query = Query.query(new Criteria().orOperator(Criteria.where("name").regex(rx, "i"), Criteria.where("slug").regex(rx, "i")));
        }
        long total = mongo.count(query, Clan.class);
        query.with(Sort.by(Sort.Direction.DESC, "createdAt")).skip((long) p * s).limit(s);
        return new PageResponse<>(mongo.find(query, Clan.class).stream().map(this::adminClan).toList(), p, s, total);
    }

    public Dto.SlugAvailability slugAvailable(String slug) {
        CurrentUser.requireSuperAdmin();
        String s = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        if (!Slugs.PATTERN.matcher(s).matches()) return new Dto.SlugAvailability(s, false, "INVALID");
        if (Slugs.isReserved(s)) return new Dto.SlugAvailability(s, false, "RESERVED");
        if (clans.existsBySlug(s)) return new Dto.SlugAvailability(s, false, "TAKEN");
        return new Dto.SlugAvailability(s, true, null);
    }

    public record ThemeInput(String primary, String secondary) {}

    public record RegisterClan(String name, String slug, String ownerUsername, Boolean ownerInvite, String ownerInviteEmail,
                               ThemeInput theme, String timezone, String bio) {}

    @Transactional
    public Dto.RegisterClanResponse register(RegisterClan req) {
        CurrentUser.requireSuperAdmin();
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty() || name.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "Clan name is 1-40 characters.", "name");
        String slug = req.slug() == null || req.slug().isBlank() ? Slugs.slugify(name) : req.slug().trim().toLowerCase(Locale.ROOT);
        Slugs.requireValidClanSlug(slug);
        if (clans.existsBySlug(slug)) throw ApiException.conflict("SLUG_TAKEN", "That clan address is taken.");
        if (req.theme() == null) throw ApiException.unprocessable("VALIDATION_FAILED", "Pick the clan colours.", "theme");

        User owner = null;
        boolean invite = Boolean.TRUE.equals(req.ownerInvite());
        if (!invite) {
            if (req.ownerUsername() == null || req.ownerUsername().isBlank()) {
                throw ApiException.unprocessable("VALIDATION_FAILED", "Choose an owner or send an invite.", "ownerUsername");
            }
            owner = users.findByUsernameLower(req.ownerUsername().trim().toLowerCase(Locale.ROOT))
                    .filter(u -> "ACTIVE".equals(u.status))
                    .orElseThrow(() -> ApiException.unprocessable("NOT_FOUND", "No player with that username.", "ownerUsername"));
        }

        Clan c = new Clan();
        c.name = name;
        c.slug = slug;
        c.theme = ClanService.buildTheme(req.theme().primary(), req.theme().secondary());
        c.timezone = MeService.validZone(req.timezone() == null ? "UTC" : req.timezone());
        c.bio = req.bio() == null || req.bio().isBlank() ? null : req.bio().trim();
        c.createdAt = Instant.now();
        clans.save(c);

        String inviteUrl = null;
        if (owner != null) {
            makeOwner(c, owner.id);
        } else {
            OwnerInvite inv = new OwnerInvite();
            inv.clanId = c.id;
            inv.token = TokenHashes.newToken();
            inv.email = req.ownerInviteEmail() == null || req.ownerInviteEmail().isBlank() ? null : req.ownerInviteEmail().trim();
            inv.createdAt = Instant.now();
            inv.expiresAt = inv.createdAt.plus(Duration.ofDays(30));
            invites.save(inv);
            inviteUrl = props.baseUrl() + "/invite/" + inv.token;
            if (inv.email != null) {
                notifications.sendEmail(inv.email, "You're invited to own " + c.name,
                        "You've been made the owner of " + c.name + " on " + props.brandName() + ".\n\n"
                                + "Sign up or log in, then open this link to claim it:\n" + inviteUrl + "\n");
            }
        }
        audit.log("CLAN_REGISTERED", "CLAN", c.id, c.name, c.id, null, Map.of("slug", c.slug), null);
        Clan fresh = clan(c.id);
        return new Dto.RegisterClanResponse(fresh.id, fresh.slug, fresh.name, props.baseUrl() + "/" + fresh.slug,
                owner == null ? null : new Dto.OwnerRef(owner.id, owner.username), inviteUrl, Views.theme(fresh.theme),
                fresh.status, fresh.createdAt);
    }

    /** Makes a user the clan owner (joins them if needed). */
    void makeOwner(Clan c, String userId) {
        Membership m = membershipService.ensureMembership(c, userId);
        m.roles.add("OWNER");
        memberships.save(m);
        Clan fresh = clan(c.id);
        fresh.ownerId = userId;
        clans.save(fresh);
        access.evict(c.id, userId);
        invites.deleteByClanId(c.id);
    }

    public record PatchClan(String name, String slug, String bio, ThemeInput theme, String timezone) {}

    public Dto.AdminClan patch(String id, PatchClan req) {
        CurrentUser.requireSuperAdmin();
        Clan c = clan(id);
        Map<String, Object> before = new HashMap<>();
        Map<String, Object> after = new HashMap<>();
        if (req.name() != null && !req.name().isBlank()) {
            before.put("name", c.name);
            c.name = req.name().trim();
            after.put("name", c.name);
        }
        if (req.slug() != null && !req.slug().equals(c.slug)) {
            String s = req.slug().trim().toLowerCase(Locale.ROOT);
            Slugs.requireValidClanSlug(s);
            if (clans.existsBySlug(s)) throw ApiException.conflict("SLUG_TAKEN", "That clan address is taken.");
            before.put("slug", c.slug);
            c.slug = s;
            after.put("slug", s);
        }
        if (req.bio() != null) c.bio = req.bio().isBlank() ? null : req.bio().trim();
        if (req.theme() != null) c.theme = ClanService.buildTheme(req.theme().primary(), req.theme().secondary());
        if (req.timezone() != null) c.timezone = MeService.validZone(req.timezone());
        clans.save(c);
        audit.log("CLAN_UPDATED", "CLAN", c.id, c.name, c.id, before, after, null);
        return adminClan(c);
    }

    public record StatusBody(String status) {}

    public Dto.AdminClan setStatus(String id, StatusBody body) {
        CurrentUser.requireSuperAdmin();
        Clan c = clan(id);
        if (!Set.of("ACTIVE", "SUSPENDED").contains(body.status())) throw ApiException.validation("Status must be ACTIVE or SUSPENDED.");
        String before = c.status;
        c.status = body.status();
        clans.save(c);
        audit.log("CLAN_STATUS_CHANGED", "CLAN", c.id, c.name, c.id, before, c.status, null);
        return adminClan(c);
    }

    public record TransferBody(String username) {}

    @Transactional
    public Dto.AdminClan transferOwner(String id, TransferBody body) {
        CurrentUser.requireSuperAdmin();
        Clan c = clan(id);
        User u = users.findByUsernameLower(body.username() == null ? "" : body.username().trim().toLowerCase(Locale.ROOT))
                .filter(x -> "ACTIVE".equals(x.status)).orElseThrow(() -> ApiException.notFound("Player"));
        membershipService.transferOwnership(c, u.id, false);
        invites.deleteByClanId(c.id);
        return adminClan(clan(id));
    }

    public Dto.AdminClan uploadLogo(String id, MultipartFile file) {
        CurrentUser.requireSuperAdmin();
        Clan c = clan(id);
        String old = c.logoUrl;
        c.logoUrl = storage.storeImage(file, "logos", c.slug);
        clans.save(c);
        storage.deleteImage(old);
        return adminClan(c);
    }

    // ---------- results ----------

    public PageResponse<Dto.AdminResultRow> results(String approval, Integer page, Integer size) {
        CurrentUser.requireSuperAdmin();
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        // pending results are the approval queue; disputed ones wait on the host and are listed for visibility
        String a = approval == null || approval.isBlank() ? "PENDING" : approval;
        Query q = Query.query(Criteria.where("approval").is(a).and("status").in("COMPLETED", "WALKOVER"));
        long total = mongo.count(q, Match.class);
        // oldest first: results are approved in the order they were played
        q.with(Sort.by(Sort.Direction.ASC, "playedAt", "recordedAt")).skip((long) p * s).limit(s);
        List<Dto.AdminResultRow> rows = new ArrayList<>();
        Map<String, TournamentViews.Ctx> ctxs = new HashMap<>();
        for (Match m : mongo.find(q, Match.class)) {
            Tournament t = mongo.findById(m.tournamentId, Tournament.class);
            if (t == null) continue;
            Clan c = clans.findById(t.hostClanId).orElse(null);
            if (c == null) continue;
            TournamentViews.Ctx ctx = ctxs.computeIfAbsent(t.id + m.id, k -> tournamentViews.ctx(t, c, List.of(m)));
            rows.add(new Dto.AdminResultRow(tournamentViews.match(ctx, m), new Dto.TournamentRef(t.id, t.slug, t.name, c.slug)));
        }
        return new PageResponse<>(rows, p, s, total);
    }

    // ---------- audit ----------

    public PageResponse<Dto.AuditEntry> audit(String action, String clanId, Instant from, Instant to, Integer page, Integer size) {
        CurrentUser.requireSuperAdmin();
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        List<Criteria> parts = new ArrayList<>();
        if (action != null && !action.isBlank() && !"ALL".equalsIgnoreCase(action)) parts.add(Criteria.where("action").is(action));
        if (clanId != null && !clanId.isBlank()) parts.add(Criteria.where("clanId").is(clanId));
        if (from != null) parts.add(Criteria.where("at").gte(from));
        if (to != null) parts.add(Criteria.where("at").lte(to));
        Query q = parts.isEmpty() ? new Query() : Query.query(new Criteria().andOperator(parts.toArray(new Criteria[0])));
        long total = mongo.count(q, AuditLog.class);
        q.with(Sort.by(Sort.Direction.DESC, "at")).skip((long) p * s).limit(s);
        List<AuditLog> logs = mongo.find(q, AuditLog.class);
        Map<String, Dto.UserLite> actors = views.liteById(logs.stream().map(l -> l.actorId).filter(java.util.Objects::nonNull).toList());
        return new PageResponse<>(logs.stream().map(l -> new Dto.AuditEntry(l.id, l.actorId == null ? null : actors.get(l.actorId),
                l.action, l.targetType, l.targetId, l.targetLabel, l.clanId, l.before, l.after, l.note, l.at)).toList(), p, s, total);
    }

    public void recomputeRatings() {
        CurrentUser.requireSuperAdmin();
        // runs on the Elo worker thread, after any replay already in progress
        elo.requestReplay(Instant.EPOCH);
        audit.log("RATINGS_RECOMPUTED", "SYSTEM", "ratings", "Full Elo recompute", null, null, null, null);
    }

    // ---------- owner invites ----------

    public Dto.OwnerInviteInfo inviteInfo(String token) {
        OwnerInvite inv = invites.findByToken(token).filter(i -> i.expiresAt.isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.notFound("Invite"));
        Clan c = clan(inv.clanId);
        return new Dto.OwnerInviteInfo(c.slug, c.name, inv.expiresAt);
    }

    @Transactional
    public Clan claimInvite(String token) {
        String uid = CurrentUser.requireId();
        OwnerInvite inv = invites.findByToken(token).filter(i -> i.expiresAt.isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.notFound("Invite"));
        Clan c = clan(inv.clanId);
        if (c.ownerId != null) throw ApiException.invalidState("This clan already has an owner.");
        makeOwner(c, uid);
        audit.log("OWNER_TRANSFERRED", "CLAN", c.id, c.name, c.id, null, uid, "Owner invite claimed");
        return clan(c.id);
    }
}
