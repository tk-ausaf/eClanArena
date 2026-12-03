package com.eclanarena.common;

import com.eclanarena.clan.Clan;
import com.eclanarena.user.Elo;
import com.eclanarena.user.User;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Small mapping helpers shared by modules. */
@Component
public class Views {
    private final Repos.UserRepo users;

    public Views(Repos.UserRepo users) {
        this.users = users;
    }

    public static Dto.UserLite userLite(User u) {
        if (u == null) return null;
        Elo e = u.elo == null ? new Elo() : u.elo;
        return new Dto.UserLite(u.id, u.username, u.displayName, u.avatarUrl, e.rounded(), e.provisional());
    }

    public static Dto.ThemeDto theme(Clan.Theme t) {
        if (t == null) return new Dto.ThemeDto("#334155", "#94A3B8", "#FFFFFF", "#1A1A1A", false);
        return new Dto.ThemeDto(t.primary, t.secondary, t.onPrimary, t.onSecondary,
                Colors.tooSimilar(t.primary, t.secondary));
    }

    public static Dto.ClanLite clanLite(Clan c) {
        if (c == null) return null;
        return new Dto.ClanLite(c.id, c.slug, c.name, c.logoUrl, theme(c.theme));
    }

    public static Dto.EloInfo eloInfo(Elo e) {
        Elo x = e == null ? new Elo() : e;
        return new Dto.EloInfo(x.rounded(), x.games, x.provisional());
    }

    /** Loads users by id in one query. Unknown ids are skipped. */
    public Map<String, User> usersById(Collection<String> ids) {
        Set<String> clean = new HashSet<>();
        for (String id : ids) if (Ids.valid(id)) clean.add(id);
        Map<String, User> out = new HashMap<>();
        if (clean.isEmpty()) return out;
        for (User u : users.findByIdIn(clean)) out.put(u.id, u);
        return out;
    }

    public Map<String, Dto.UserLite> liteById(Collection<String> ids) {
        Map<String, Dto.UserLite> out = new HashMap<>();
        usersById(ids).forEach((k, v) -> out.put(k, userLite(v)));
        return out;
    }

    public java.util.List<Dto.UserLite> lites(java.util.List<String> ids, Map<String, Dto.UserLite> cache) {
        return ids.stream().map(cache::get).filter(Objects::nonNull).toList();
    }
}
