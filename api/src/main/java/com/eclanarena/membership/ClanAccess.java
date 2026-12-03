package com.eclanarena.membership;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Repos;
import com.eclanarena.subteam.Subteam;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Clan-scoped authorisation. Every write checks the caller's membership in the clan that owns the
 * resource. Memberships are cached for 60 seconds and evicted on any role or membership change.
 */
@Component
public class ClanAccess {
    private static final long TTL_MS = 60_000;

    private record Cached(Optional<Membership> membership, long at) {}

    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final Repos.ClanRepo clans;
    private final Repos.MembershipRepo memberships;
    private final MongoTemplate mongo;

    public ClanAccess(Repos.ClanRepo clans, Repos.MembershipRepo memberships, MongoTemplate mongo) {
        this.clans = clans;
        this.memberships = memberships;
        this.mongo = mongo;
    }

    /** Clan by slug; suspended clans are hidden from everyone but the super admin. */
    public Clan clanBySlug(String slug) {
        Clan c = clans.findBySlug(slug == null ? "" : slug.toLowerCase()).orElseThrow(() -> ApiException.notFound("Clan"));
        if (!c.active() && !CurrentUser.superAdmin()) throw ApiException.notFound("Clan");
        return c;
    }

    public Clan clanById(String id) {
        Clan c = clans.findById(id).orElseThrow(() -> ApiException.notFound("Clan"));
        if (!c.active() && !CurrentUser.superAdmin()) throw ApiException.notFound("Clan");
        return c;
    }

    public Optional<Membership> membership(String clanId, String userId) {
        if (userId == null) return Optional.empty();
        String key = clanId + ":" + userId;
        Cached c = cache.get(key);
        long now = System.currentTimeMillis();
        if (c == null || now - c.at > TTL_MS) {
            Optional<Membership> m = memberships.findByClanIdAndUserId(clanId, userId).filter(Membership::active);
            c = new Cached(m, now);
            cache.put(key, c);
        }
        return c.membership;
    }

    public void evict(String clanId, String userId) {
        cache.remove(clanId + ":" + userId);
    }

    public boolean isMember(Clan clan, String userId) {
        return membership(clan.id, userId).isPresent();
    }

    public boolean isOwner(Clan clan, String userId) {
        return userId != null && userId.equals(clan.ownerId);
    }

    public boolean isAdmin(Clan clan, String userId) {
        if (userId == null) return false;
        if (isOwner(clan, userId)) return true;
        return membership(clan.id, userId).map(m -> m.has("ADMIN") || m.has("OWNER")).orElse(false);
    }

    public boolean isHost(Clan clan, String userId) {
        if (isAdmin(clan, userId)) return true;
        return membership(clan.id, userId).map(m -> m.has("HOST")).orElse(false);
    }

    public boolean isCaptainInClan(Clan clan, String userId) {
        if (userId == null) return false;
        return mongo.exists(Query.query(Criteria.where("clanId").is(clan.id).and("captainIds").is(userId)), Subteam.class);
    }

    public boolean isCaptainOf(Subteam team, String userId) {
        return userId != null && team.captainIds.contains(userId);
    }

    // ---- caller-based shortcuts ----

    public boolean callerCanManage(Clan clan) {
        return CurrentUser.superAdmin() || isAdmin(clan, CurrentUser.idOrNull());
    }

    public boolean callerCanHost(Clan clan) {
        return CurrentUser.superAdmin() || isHost(clan, CurrentUser.idOrNull());
    }

    public boolean callerIsOwner(Clan clan) {
        return CurrentUser.superAdmin() || isOwner(clan, CurrentUser.idOrNull());
    }

    public void requireManage(Clan clan) {
        CurrentUser.requireId();
        if (!callerCanManage(clan)) throw ApiException.forbidden();
    }

    public void requireHost(Clan clan) {
        CurrentUser.requireId();
        if (!callerCanHost(clan)) throw ApiException.forbidden();
    }

    public void requireOwner(Clan clan) {
        CurrentUser.requireId();
        if (!callerIsOwner(clan)) throw ApiException.forbidden();
    }

    /** Display roles: stored roles plus derived CAPTAIN and MEMBER. */
    public List<String> displayRoles(Clan clan, Membership m, boolean captain) {
        List<String> out = new ArrayList<>();
        if (m == null) return out;
        if (m.userId.equals(clan.ownerId) || m.has("OWNER")) out.add("OWNER");
        if (m.has("ADMIN")) out.add("ADMIN");
        if (m.has("HOST")) out.add("HOST");
        if (captain) out.add("CAPTAIN");
        if (out.isEmpty()) out.add("MEMBER");
        return out;
    }
}
