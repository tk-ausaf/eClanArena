package com.eclanarena.membership;

import com.eclanarena.admin.AuditService;
import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.RateLimiter;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.user.Elo;
import com.eclanarena.user.User;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class MembershipService {
    private final MongoTemplate mongo;
    private final Repos.MembershipRepo memberships;
    private final Repos.JoinRequestRepo requests;
    private final Repos.ClanRepo clans;
    private final Repos.UserRepo users;
    private final Repos.SubteamRepo subteams;
    private final ClanAccess access;
    private final Views views;
    private final NotificationService notifications;
    private final AuditService audit;
    private final RateLimiter limiter;

    public MembershipService(MongoTemplate mongo, Repos.MembershipRepo memberships, Repos.JoinRequestRepo requests,
                             Repos.ClanRepo clans, Repos.UserRepo users, Repos.SubteamRepo subteams, ClanAccess access,
                             Views views, NotificationService notifications, AuditService audit, RateLimiter limiter) {
        this.mongo = mongo;
        this.memberships = memberships;
        this.requests = requests;
        this.clans = clans;
        this.users = users;
        this.subteams = subteams;
        this.access = access;
        this.views = views;
        this.notifications = notifications;
        this.audit = audit;
        this.limiter = limiter;
    }

    // ---------- members ----------

    /** Ids of captains in a clan, by subteam. */
    public Set<String> captainIds(String clanId) {
        Set<String> out = new HashSet<>();
        subteams.findByClanIdOrderByNameAsc(clanId).forEach(t -> out.addAll(t.captainIds));
        return out;
    }

    public List<Dto.Member> allMembers(Clan clan) {
        List<Membership> ms = memberships.findByClanIdAndStatus(clan.id, "ACTIVE");
        Map<String, User> us = views.usersById(ms.stream().map(m -> m.userId).toList());
        Map<String, Subteam> teams = new HashMap<>();
        subteams.findByClanIdOrderByNameAsc(clan.id).forEach(t -> teams.put(t.id, t));
        Set<String> captains = new HashSet<>();
        teams.values().forEach(t -> captains.addAll(t.captainIds));
        List<Dto.Member> out = new ArrayList<>();
        for (Membership m : ms) {
            User u = us.get(m.userId);
            if (u == null) continue;
            out.add(member(clan, m, u, teams.get(m.subteamId), captains.contains(u.id)));
        }
        out.sort(Comparator.comparingInt((Dto.Member m) -> rankOf(m.roles())).thenComparing(Comparator.comparingInt(Dto.Member::elo).reversed()));
        return out;
    }

    private static int rankOf(List<String> roles) {
        if (roles.contains("OWNER")) return 0;
        if (roles.contains("ADMIN")) return 1;
        if (roles.contains("HOST")) return 2;
        if (roles.contains("CAPTAIN")) return 3;
        return 4;
    }

    public Dto.Member member(Clan clan, Membership m, User u, Subteam team, boolean captain) {
        Elo e = u.elo == null ? new Elo() : u.elo;
        return new Dto.Member(u.id, u.username, u.displayName, u.avatarUrl, access.displayRoles(clan, m, captain),
                team == null ? null : new Dto.SubteamRef(team.id, team.name, team.slug), e.rounded(), e.games,
                e.provisional(), m.joinedAt);
    }

    private Dto.Member memberOf(Clan clan, String userId) {
        Membership m = memberships.findByClanIdAndUserId(clan.id, userId).filter(Membership::active)
                .orElseThrow(() -> ApiException.notFound("Member"));
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("Member"));
        Subteam t = m.subteamId == null ? null : subteams.findById(m.subteamId).orElse(null);
        return member(clan, m, u, t, captainIds(clan.id).contains(userId));
    }

    public PageResponse<Dto.Member> list(String slug, String q, String subteam, Integer page, Integer size) {
        Clan clan = access.clanBySlug(slug);
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Map<String, Subteam> teams = new HashMap<>();
        subteams.findByClanIdOrderByNameAsc(clan.id).forEach(t -> teams.put(t.id, t));
        Set<String> captains = new HashSet<>();
        teams.values().forEach(t -> captains.addAll(t.captainIds));

        // filter, join users, sort by role then Elo, and page inside MongoDB
        Document match = new Document("clanId", clan.id).append("status", "ACTIVE");
        if (subteam != null && !subteam.isBlank() && !"all".equalsIgnoreCase(subteam)) {
            if ("none".equalsIgnoreCase(subteam)) {
                match.append("subteamId", null);
            } else {
                String teamId = teams.values().stream().filter(t -> t.id.equals(subteam) || subteam.equals(t.slug))
                        .map(t -> t.id).findFirst().orElse(null);
                if (teamId == null) return new PageResponse<>(List.of(), p, s, 0);
                match.append("subteamId", teamId);
            }
        }
        List<Document> pipeline = new ArrayList<>();
        pipeline.add(new Document("$match", match));
        pipeline.add(new Document("$lookup", new Document("from", mongo.getCollectionName(User.class))
                .append("let", new Document("uid", new Document("$convert", new Document("input", "$userId")
                        .append("to", "objectId").append("onError", null).append("onNull", null))))
                .append("pipeline", List.of(new Document("$match", new Document("$expr", new Document("$eq", List.of("$_id", "$$uid"))))))
                .append("as", "u")));
        pipeline.add(new Document("$unwind", "$u"));
        String needle = q == null ? "" : q.trim();
        if (!needle.isEmpty()) {
            String rx = escapeRegex(needle);
            pipeline.add(new Document("$match", new Document("$or", List.of(
                    new Document("u.username", new Document("$regex", rx).append("$options", "i")),
                    new Document("u.displayName", new Document("$regex", rx).append("$options", "i"))))));
        }
        List<Document> roleBranches = List.of(
                branch(new Document("$in", List.of("OWNER",
                        new Document("$ifNull", List.of("$roles", List.of())))), 0),
                branch(new Document("$in", List.of("ADMIN",
                        new Document("$ifNull", List.of("$roles", List.of())))), 1),
                branch(new Document("$in", List.of("HOST",
                        new Document("$ifNull", List.of("$roles", List.of())))), 2),
                branch(new Document("$in", List.of("$userId", new ArrayList<>(captains))), 3));
        pipeline.add(new Document("$addFields", new Document("roleRank",
                new Document("$switch", new Document("branches", roleBranches).append("default", 4)))));
        pipeline.add(new Document("$sort", new Document("roleRank", 1).append("u.elo.rating", -1).append("_id", 1)));
        pipeline.add(new Document("$facet", new Document("total", List.of(new Document("$count", "n")))
                .append("page", List.of(new Document("$skip", (long) p * s), new Document("$limit", s)))));
        Document facet = mongo.getCollection(mongo.getCollectionName(Membership.class)).aggregate(pipeline).first();
        if (facet == null) return new PageResponse<>(List.of(), p, s, 0);
        List<Document> totalDocs = facet.getList("total", Document.class);
        long total = totalDocs.isEmpty() ? 0 : ((Number) totalDocs.get(0).get("n")).longValue();
        List<Dto.Member> items = new ArrayList<>();
        for (Document d : facet.getList("page", Document.class)) {
            Document ud = (Document) d.remove("u");
            d.remove("roleRank");
            Membership m = mongo.getConverter().read(Membership.class, d);
            User u = mongo.getConverter().read(User.class, ud);
            items.add(member(clan, m, u, m.subteamId == null ? null : teams.get(m.subteamId), captains.contains(u.id)));
        }
        return new PageResponse<>(items, p, s, total);
    }

    private static Document branch(Document when, int then) {
        return new Document("case", when).append("then", then);
    }

    private static String escapeRegex(String s) {
        return s.replaceAll("[\\\\^$.|?*+()\\[\\]{}]", "\\\\$0");
    }

    public record RolesRequest(List<String> roles) {}

    public Dto.Member setRoles(String slug, String userId, RolesRequest req) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        Membership m = memberships.findByClanIdAndUserId(clan.id, userId).filter(Membership::active)
                .orElseThrow(() -> ApiException.notFound("Member"));
        if (userId.equals(clan.ownerId)) throw ApiException.invalidState("The owner's roles can't be changed.");
        Set<String> wanted = new LinkedHashSet<>(req.roles() == null ? List.of() : req.roles());
        if (!Set.of("ADMIN", "HOST").containsAll(wanted)) throw ApiException.validation("Roles can be ADMIN or HOST.");
        boolean adminChanged = wanted.contains("ADMIN") != m.has("ADMIN");
        if (adminChanged && !access.callerIsOwner(clan)) throw ApiException.forbidden("Only the owner can grant or remove Admin.");
        if (!access.callerIsOwner(clan) && m.has("ADMIN") && !userId.equals(CurrentUser.idOrNull())) {
            // admins can change Host on other admins only through the owner
            if (wanted.contains("HOST") != m.has("HOST")) throw ApiException.forbidden("Only the owner can change another admin's roles.");
        }
        Set<String> before = new LinkedHashSet<>(m.roles);
        m.roles.removeIf(r -> r.equals("ADMIN") || r.equals("HOST"));
        m.roles.addAll(wanted);
        memberships.save(m);
        access.evict(clan.id, userId);
        if (!before.equals(m.roles)) {
            Set<String> granted = new LinkedHashSet<>(m.roles);
            granted.removeAll(before);
            Set<String> removed = new LinkedHashSet<>(before);
            removed.removeAll(m.roles);
            User u = users.findById(userId).orElse(null);
            String label = (u == null ? userId : u.displayName);
            audit.log(granted.isEmpty() ? "ROLE_REVOKED" : "ROLE_GRANTED", "MEMBERSHIP", m.id,
                    label + " -> " + String.join(", ", granted.isEmpty() ? removed : granted), clan.id, before, m.roles, null);
            String text = granted.isEmpty()
                    ? "Your " + String.join(", ", lower(removed)) + " role in " + clan.name + " was removed"
                    : "You're now " + String.join(", ", lower(granted)) + " in " + clan.name;
            notifications.notifyOne(userId, "ROLE_CHANGED", text, "/" + clan.slug, Map.of("clanSlug", clan.slug));
        }
        return memberOf(clan, userId);
    }

    private static List<String> lower(Set<String> roles) {
        return roles.stream().map(r -> r.charAt(0) + r.substring(1).toLowerCase(Locale.ROOT)).toList();
    }

    public record SubteamAssign(String subteamId) {}

    public Dto.Member setSubteam(String slug, String userId, SubteamAssign req) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        Membership m = memberships.findByClanIdAndUserId(clan.id, userId).filter(Membership::active)
                .orElseThrow(() -> ApiException.notFound("Member"));
        moveToSubteam(clan, m, req.subteamId());
        return memberOf(clan, userId);
    }

    /** A player is in at most one subteam per clan; moving drops captaincy of the old one. */
    public void moveToSubteam(Clan clan, Membership m, String subteamId) {
        if (subteamId != null) {
            Subteam t = subteams.findById(subteamId).filter(x -> x.clanId.equals(clan.id))
                    .orElseThrow(() -> ApiException.notFound("Subteam"));
            subteamId = t.id;
        }
        if (m.subteamId != null && !m.subteamId.equals(subteamId)) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(m.subteamId)), new Update().pull("captainIds", m.userId),
                    Subteam.class);
        }
        m.subteamId = subteamId;
        memberships.save(m);
    }

    public void remove(String slug, String userId) {
        Clan clan = access.clanBySlug(slug);
        String me = CurrentUser.requireId();
        boolean self = me.equals(userId);
        if (userId.equals(clan.ownerId)) {
            throw ApiException.invalidState(self ? "Transfer ownership before leaving your clan." : "The owner can't be removed.");
        }
        if (!self) {
            access.requireManage(clan);
            Membership target = memberships.findByClanIdAndUserId(clan.id, userId).orElse(null);
            if (target != null && target.has("ADMIN") && !access.callerIsOwner(clan)) {
                throw ApiException.forbidden("Only the owner can remove an admin.");
            }
        }
        Membership m = memberships.findByClanIdAndUserId(clan.id, userId).filter(Membership::active)
                .orElseThrow(() -> ApiException.notFound("Member"));
        if (m.subteamId != null) {
            mongo.updateFirst(Query.query(Criteria.where("_id").is(m.subteamId)), new Update().pull("captainIds", userId), Subteam.class);
        }
        m.status = self ? "LEFT" : "REMOVED";
        m.roles.clear();
        m.subteamId = null;
        memberships.save(m);
        access.evict(clan.id, userId);
        refreshCount(clan);
        if (!self) {
            audit.log("MEMBER_REMOVED", "MEMBERSHIP", m.id, users.findById(userId).map(u -> u.displayName).orElse(userId),
                    clan.id, null, null, null);
        }
    }

    public record TransferRequest(String userId) {}

    public void transferOwnership(Clan clan, String newOwnerId, boolean requireCallerOwner) {
        if (requireCallerOwner) access.requireOwner(clan);
        Membership target = memberships.findByClanIdAndUserId(clan.id, newOwnerId).filter(Membership::active).orElse(null);
        if (target == null) {
            // super admin may hand a clan to a non-member; they join as owner
            if (!CurrentUser.superAdmin()) throw ApiException.validation("The new owner must be a member of the clan.");
            target = ensureMembership(clan, newOwnerId);
        }
        String oldOwner = clan.ownerId;
        if (oldOwner != null) {
            memberships.findByClanIdAndUserId(clan.id, oldOwner).ifPresent(m -> {
                m.roles.remove("OWNER");
                if (m.active()) m.roles.add("ADMIN");
                memberships.save(m);
                access.evict(clan.id, oldOwner);
            });
        }
        target.roles.add("OWNER");
        target.roles.remove("ADMIN");
        memberships.save(target);
        access.evict(clan.id, newOwnerId);
        clan.ownerId = newOwnerId;
        clans.save(clan);
        audit.log("OWNER_TRANSFERRED", "CLAN", clan.id, clan.name, clan.id, oldOwner, newOwnerId, null);
        notifications.notifyOne(newOwnerId, "ROLE_CHANGED", "You're now the owner of " + clan.name, "/" + clan.slug,
                Map.of("clanSlug", clan.slug));
    }

    public Clan transfer(String slug, TransferRequest req) {
        Clan clan = access.clanBySlug(slug);
        transferOwnership(clan, req.userId(), true);
        return clan;
    }

    /** Creates or reactivates a membership. */
    public Membership ensureMembership(Clan clan, String userId) {
        Membership m = memberships.findByClanIdAndUserId(clan.id, userId).orElse(null);
        if (m != null && m.active()) return m;
        if (m == null) {
            m = new Membership();
            m.clanId = clan.id;
            m.userId = userId;
        }
        m.status = "ACTIVE";
        m.roles.clear();
        m.subteamId = null;
        m.joinedAt = Instant.now();
        memberships.save(m);
        access.evict(clan.id, userId);
        refreshCount(clan);
        users.findById(userId).ifPresent(u -> {
            if (u.primaryClanId == null) {
                u.primaryClanId = clan.id;
                users.save(u);
            }
        });
        return m;
    }

    public record AddMember(String username) {}

    public Dto.Member addDirect(String slug, AddMember req) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        User u = users.findByUsernameLower(req.username() == null ? "" : req.username().toLowerCase(Locale.ROOT))
                .filter(x -> "ACTIVE".equals(x.status)).orElseThrow(() -> ApiException.notFound("Player"));
        if (access.isMember(clan, u.id)) throw ApiException.conflict("ALREADY_MEMBER", "Already a member.");
        ensureMembership(clan, u.id);
        requests.findByClanIdAndUserIdAndStatus(clan.id, u.id, "PENDING").ifPresent(r -> {
            r.status = "APPROVED";
            r.decidedBy = CurrentUser.idOrNull();
            r.decidedAt = Instant.now();
            requests.save(r);
        });
        return memberOf(clan, u.id);
    }

    private void refreshCount(Clan clan) {
        int count = (int) memberships.countByClanIdAndStatus(clan.id, "ACTIVE");
        mongo.updateFirst(Query.query(Criteria.where("_id").is(clan.id)), Update.update("memberCount", count), Clan.class);
        clan.memberCount = count;
    }

    // ---------- join requests ----------

    public record JoinRequestBody(String message) {}

    public Dto.JoinRequestDto requestToJoin(String slug, JoinRequestBody body) {
        Clan clan = access.clanBySlug(slug);
        String uid = CurrentUser.requireId();
        User u = users.findById(uid).orElseThrow(ApiException::unauthenticated);
        if (!u.emailVerified) throw ApiException.conflict("EMAIL_NOT_VERIFIED", "Confirm your email before joining clans.");
        if (!"OPEN".equals(clan.joinPolicy)) throw ApiException.invalidState(clan.name + " is invite only.");
        if (access.isMember(clan, uid)) throw ApiException.conflict("ALREADY_MEMBER", "You're already in " + clan.name + ".");
        if (requests.findByClanIdAndUserIdAndStatus(clan.id, uid, "PENDING").isPresent()) {
            throw ApiException.conflict("REQUEST_PENDING", "Your request is already pending.");
        }
        limiter.require("join:" + uid, 10, Duration.ofHours(1));
        String msg = body == null || body.message() == null ? null : body.message().trim();
        if (msg != null && msg.length() > 200) throw ApiException.unprocessable("VALIDATION_FAILED", "Messages are up to 200 characters.", "message");
        JoinRequest r = new JoinRequest();
        r.clanId = clan.id;
        r.userId = uid;
        r.message = msg == null || msg.isEmpty() ? null : msg;
        r.createdAt = Instant.now();
        requests.save(r);
        notifications.notify(managers(clan), "JOIN_REQUEST_RECEIVED", u.displayName + " asked to join " + clan.name,
                "/" + clan.slug + "/manage/requests", Map.of("clanSlug", clan.slug, "requestId", r.id));
        return joinDto(clan, r, u);
    }

    /** Owner and admins of a clan. */
    public List<String> managers(Clan clan) {
        Set<String> out = new LinkedHashSet<>();
        if (clan.ownerId != null) out.add(clan.ownerId);
        memberships.findByClanIdAndStatus(clan.id, "ACTIVE").stream().filter(m -> m.has("ADMIN")).forEach(m -> out.add(m.userId));
        return new ArrayList<>(out);
    }

    public List<Dto.JoinRequestDto> listRequests(String slug, String status) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        List<JoinRequest> rs = requests.findByClanIdAndStatusOrderByCreatedAtAsc(clan.id, status == null ? "PENDING" : status);
        Map<String, User> us = views.usersById(rs.stream().map(r -> r.userId).toList());
        return rs.stream().filter(r -> us.containsKey(r.userId)).map(r -> joinDto(clan, r, us.get(r.userId))).toList();
    }

    public record Decision(String decision, String subteamId) {}

    public Dto.JoinRequestDto decide(String slug, String requestId, Decision d) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        JoinRequest r = requests.findById(requestId).filter(x -> x.clanId.equals(clan.id))
                .orElseThrow(() -> ApiException.notFound("Join request"));
        if (!"PENDING".equals(r.status)) throw ApiException.invalidState("This request was already decided.");
        boolean approve = "APPROVE".equals(d.decision());
        if (!approve && !"DECLINE".equals(d.decision())) throw ApiException.validation("Decision must be APPROVE or DECLINE.");
        r.status = approve ? "APPROVED" : "DECLINED";
        r.decidedBy = CurrentUser.idOrNull();
        r.decidedAt = Instant.now();
        if (approve) {
            Membership m = ensureMembership(clan, r.userId);
            if (d.subteamId() != null && !d.subteamId().isBlank()) moveToSubteam(clan, m, d.subteamId());
            r.membershipId = m.id;
        }
        requests.save(r);
        notifications.notifyOne(r.userId, "JOIN_REQUEST_DECIDED",
                approve ? "Welcome to " + clan.name + "! Your request was approved" : "Your request to join " + clan.name + " was declined",
                approve ? "/" + clan.slug : "/clans", Map.of("clanSlug", clan.slug, "requestId", r.id));
        User u = users.findById(r.userId).orElse(null);
        return joinDto(clan, r, u);
    }

    public void withdraw(String slug, String requestId) {
        Clan clan = access.clanBySlug(slug);
        String uid = CurrentUser.requireId();
        JoinRequest r = requests.findById(requestId).filter(x -> x.clanId.equals(clan.id) && x.userId.equals(uid))
                .orElseThrow(() -> ApiException.notFound("Join request"));
        if (!"PENDING".equals(r.status)) throw ApiException.invalidState("This request was already decided.");
        r.status = "WITHDRAWN";
        r.decidedAt = Instant.now();
        requests.save(r);
    }

    private Dto.JoinRequestDto joinDto(Clan clan, JoinRequest r, User u) {
        Dto.JoinUser ju = null;
        if (u != null) {
            List<Membership> others = memberships.findByUserIdAndStatusOrderByJoinedAtAsc(u.id, "ACTIVE");
            List<Dto.ClanRef> otherClans = clans.findByIdIn(others.stream().map(m -> m.clanId).filter(id -> !id.equals(clan.id)).toList())
                    .stream().map(c -> new Dto.ClanRef(c.slug, c.name)).toList();
            Elo e = u.elo == null ? new Elo() : u.elo;
            ju = new Dto.JoinUser(u.id, u.username, u.displayName, u.avatarUrl, e.rounded(), e.provisional(), otherClans);
        }
        return new Dto.JoinRequestDto(r.id, clan.slug, ju, r.message, r.status, r.membershipId, r.createdAt, r.decidedAt);
    }
}
