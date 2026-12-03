package com.eclanarena.clan;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Colors;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.media.StorageService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.JoinRequest;
import com.eclanarena.membership.Membership;
import com.eclanarena.user.MeService;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ClanService {
    private final MongoTemplate mongo;
    private final Repos.ClanRepo clans;
    private final Repos.UserRepo users;
    private final Repos.OwnerInviteRepo invites;
    private final ClanAccess access;
    private final StorageService storage;

    public ClanService(MongoTemplate mongo, Repos.ClanRepo clans, Repos.UserRepo users, Repos.OwnerInviteRepo invites,
                       ClanAccess access, StorageService storage) {
        this.mongo = mongo;
        this.clans = clans;
        this.users = users;
        this.invites = invites;
        this.access = access;
        this.storage = storage;
    }

    /** Builds a full theme, deriving readable text colours. */
    public static Clan.Theme buildTheme(String primary, String secondary) {
        String p = Colors.normalize(primary), s = Colors.normalize(secondary);
        return new Clan.Theme(p, s, Colors.readableOn(p), Colors.readableOn(s));
    }

    public PageResponse<Dto.ClanSummary> list(String q, String sort, Boolean accepting, Integer page, Integer size) {
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Criteria c = Criteria.where("status").is("ACTIVE");
        if (q != null && !q.isBlank()) {
            String rx = Pattern.quote(q.trim());
            c = c.orOperator(Criteria.where("name").regex(rx, "i"), Criteria.where("slug").regex(rx, "i"));
        }
        if (Boolean.TRUE.equals(accepting)) c = c.and("joinPolicy").is("OPEN");
        Query query = Query.query(c);
        long total = mongo.count(query, Clan.class);
        Sort order = switch (sort == null ? "elo" : sort) {
            case "members" -> Sort.by(Sort.Direction.DESC, "memberCount");
            case "name" -> Sort.by(Sort.Direction.ASC, "name");
            case "new" -> Sort.by(Sort.Direction.DESC, "createdAt");
            default -> Sort.by(Sort.Direction.DESC, "elo.rating").and(Sort.by("name"));
        };
        query.with(order).skip((long) p * s).limit(s);
        List<Clan> found = mongo.find(query, Clan.class);
        Relations rel = relations(found.stream().map(x -> x.id).toList());
        return new PageResponse<>(found.stream().map(x -> summary(x, rel)).toList(), p, s, total);
    }

    /** Caller's membership and pending requests for a set of clans. */
    public record Relations(Set<String> memberOf, Map<String, String> pendingRequestIds) {}

    public Relations relations(List<String> clanIds) {
        String uid = CurrentUser.idOrNull();
        if (uid == null || clanIds.isEmpty()) return new Relations(Set.of(), Map.of());
        Set<String> member = new java.util.HashSet<>();
        mongo.find(Query.query(Criteria.where("userId").is(uid).and("status").is("ACTIVE").and("clanId").in(clanIds)),
                Membership.class).forEach(m -> member.add(m.clanId));
        Map<String, String> pending = new HashMap<>();
        mongo.find(Query.query(Criteria.where("userId").is(uid).and("status").is("PENDING").and("clanId").in(clanIds)),
                JoinRequest.class).forEach(r -> pending.put(r.clanId, r.id));
        return new Relations(member, pending);
    }

    public Dto.ClanSummary summary(Clan c, Relations rel) {
        String relation = null, reqId = null;
        if (CurrentUser.id().isPresent()) {
            if (rel.memberOf().contains(c.id)) relation = "MEMBER";
            else if (rel.pendingRequestIds().containsKey(c.id)) {
                relation = "PENDING";
                reqId = rel.pendingRequestIds().get(c.id);
            } else relation = "NONE";
        }
        return new Dto.ClanSummary(c.id, c.slug, c.name, c.logoUrl, Views.theme(c.theme), c.bio, c.memberCount,
                c.elo.rounded(), c.elo.games, c.titles, c.joinPolicy, c.status, relation, reqId);
    }

    public Dto.ClanDetail detail(String slug) {
        return detail(access.clanBySlug(slug));
    }

    public Dto.ClanDetail detail(Clan c) {
        Relations rel = relations(List.of(c.id));
        Dto.ClanSummary s = summary(c, rel);
        String uid = CurrentUser.idOrNull();
        List<String> myRoles = access.membership(c.id, uid)
                .map(m -> access.displayRoles(c, m, access.isCaptainInClan(c, uid))).orElse(List.of());
        Dto.UserLite owner = c.ownerId == null ? null : users.findById(c.ownerId).map(Views::userLite).orElse(null);
        boolean invitePending = c.ownerId == null && invites.findFirstByClanId(c.id).isPresent();
        return new Dto.ClanDetail(s.id(), s.slug(), s.name(), s.logoUrl(), s.theme(), s.bio(), s.memberCount(), s.elo(),
                s.clanMatches(), s.titles(), s.joinPolicy(), s.status(), s.myRelation(), s.myRequestId(), c.timezone,
                owner, invitePending, c.createdAt, c.versionValue(), myRoles, access.callerCanManage(c),
                access.callerCanHost(c));
    }

    public record UpdateClan(String name, String bio, String timezone, String joinPolicy, ThemeInput theme, Long version) {}

    public record ThemeInput(String primary, String secondary) {}

    public Dto.ClanDetail update(String slug, UpdateClan req) {
        Clan c = access.clanBySlug(slug);
        access.requireManage(c);
        if (req.version() != null && req.version() != c.versionValue()) throw ApiException.versionConflict();
        if (req.name() != null) {
            String n = req.name().trim();
            if (n.isEmpty() || n.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "Name is 1-40 characters.", "name");
            c.name = n;
        }
        if (req.bio() != null) {
            if (req.bio().length() > 200) throw ApiException.unprocessable("VALIDATION_FAILED", "Bio is up to 200 characters.", "bio");
            c.bio = req.bio().isBlank() ? null : req.bio().trim();
        }
        if (req.timezone() != null) c.timezone = MeService.validZone(req.timezone());
        if (req.joinPolicy() != null) {
            if (!Set.of("OPEN", "INVITE_ONLY").contains(req.joinPolicy())) throw ApiException.validation("Unknown join policy.");
            c.joinPolicy = req.joinPolicy();
        }
        if (req.theme() != null) c.theme = buildTheme(req.theme().primary(), req.theme().secondary());
        clans.save(c);
        return detail(c);
    }

    public Dto.ClanDetail uploadLogo(String slug, MultipartFile file) {
        Clan c = access.clanBySlug(slug);
        access.requireManage(c);
        String old = c.logoUrl;
        c.logoUrl = storage.storeImage(file, "logos", c.slug);
        clans.save(c);
        storage.deleteImage(old);
        return detail(c);
    }
}
