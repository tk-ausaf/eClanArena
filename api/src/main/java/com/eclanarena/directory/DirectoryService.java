package com.eclanarena.directory;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Views;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.user.User;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cross-clan search for pickers (tournament invites). Returns public fields only: never emails or roles.
 * Search terms are quoted before they reach a regex, so user input can't inject patterns.
 */
@Service
public class DirectoryService {
    /** Cap on matching clans used to widen a subteam search by clan name. */
    private static final int CLAN_MATCH_LIMIT = 50;

    private final MongoTemplate mongo;

    public DirectoryService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public record DirectoryClan(String id, String slug, String name, String logoUrl, int memberCount) {}

    public record DirectorySubteam(String id, String slug, String name, String clanId, String clanSlug, String clanName,
                                   String clanLogoUrl) {}

    public PageResponse<Dto.UserLite> players(String q, Integer page, Integer size) {
        CurrentUser.requireId();
        int p = PageResponse.clampPage(page), s = clampSize(size);
        Criteria c = Criteria.where("status").is("ACTIVE");
        String rx = quoted(q);
        if (rx != null) c = c.orOperator(Criteria.where("username").regex("^" + rx, "i"), Criteria.where("displayName").regex(rx, "i"));
        Query query = Query.query(c);
        long total = mongo.count(query, User.class);
        query.with(Sort.by("displayName")).skip((long) p * s).limit(s);
        query.fields().include("username", "displayName", "avatarUrl", "elo");
        return new PageResponse<>(mongo.find(query, User.class).stream().map(Views::userLite).toList(), p, s, total);
    }

    public PageResponse<DirectoryClan> clans(String q, Integer page, Integer size) {
        CurrentUser.requireId();
        int p = PageResponse.clampPage(page), s = clampSize(size);
        Criteria c = Criteria.where("status").is("ACTIVE");
        String rx = quoted(q);
        if (rx != null) c = c.orOperator(Criteria.where("name").regex(rx, "i"), Criteria.where("slug").regex("^" + rx, "i"));
        Query query = Query.query(c);
        long total = mongo.count(query, Clan.class);
        query.with(Sort.by("name")).skip((long) p * s).limit(s);
        List<DirectoryClan> items = mongo.find(query, Clan.class).stream()
                .map(x -> new DirectoryClan(x.id, x.slug, x.name, x.logoUrl, x.memberCount)).toList();
        return new PageResponse<>(items, p, s, total);
    }

    /** Subteams of active clans whose own name/slug matches, or whose clan's name matches. */
    public PageResponse<DirectorySubteam> subteams(String q, Integer page, Integer size) {
        CurrentUser.requireId();
        int p = PageResponse.clampPage(page), s = clampSize(size);
        List<String> suspended = mongo.find(Query.query(Criteria.where("status").ne("ACTIVE")).limit(10_000), Clan.class)
                .stream().map(x -> x.id).toList();
        Criteria c = Criteria.where("clanId").nin(suspended);
        String rx = quoted(q);
        if (rx != null) {
            List<String> clanHits = mongo.find(Query.query(Criteria.where("status").is("ACTIVE")
                    .orOperator(Criteria.where("name").regex(rx, "i"), Criteria.where("slug").regex("^" + rx, "i")))
                    .limit(CLAN_MATCH_LIMIT), Clan.class).stream().map(x -> x.id).toList();
            c = c.orOperator(Criteria.where("name").regex(rx, "i"), Criteria.where("slug").regex("^" + rx, "i"),
                    Criteria.where("clanId").in(clanHits));
        }
        Query query = Query.query(c);
        long total = mongo.count(query, Subteam.class);
        query.with(Sort.by("name")).skip((long) p * s).limit(s);
        List<Subteam> found = mongo.find(query, Subteam.class);
        Map<String, Clan> clanById = new HashMap<>();
        List<String> clanIds = found.stream().map(x -> x.clanId).distinct().toList();
        mongo.find(Query.query(Criteria.where("_id").in(clanIds)), Clan.class).forEach(x -> clanById.put(x.id, x));
        List<DirectorySubteam> items = found.stream().map(st -> {
            Clan cl = clanById.get(st.clanId);
            return new DirectorySubteam(st.id, st.slug, st.name, st.clanId, cl == null ? null : cl.slug,
                    cl == null ? null : cl.name, cl == null ? null : cl.logoUrl);
        }).toList();
        return new PageResponse<>(items, p, s, total);
    }

    private static int clampSize(Integer size) {
        return Math.min(PageResponse.clampSize(size), 50);
    }

    private static String quoted(String q) {
        if (q == null || q.isBlank()) return null;
        String t = q.trim();
        if (t.length() > 60) t = t.substring(0, 60);
        return Pattern.quote(t);
    }
}
