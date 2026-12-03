package com.eclanarena.tournament;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Repos;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.subteam.Subteam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Who may run a tournament and who manages each entry. */
@Component
public class TournamentAccess {
    private final ClanAccess clanAccess;
    private final Repos.ClanRepo clans;
    private final Repos.SubteamRepo subteams;
    private final Repos.TournamentRepo tournaments;
    private final Repos.MembershipRepo memberships;

    public TournamentAccess(ClanAccess clanAccess, Repos.ClanRepo clans, Repos.SubteamRepo subteams,
                            Repos.TournamentRepo tournaments, Repos.MembershipRepo memberships) {
        this.clanAccess = clanAccess;
        this.clans = clans;
        this.subteams = subteams;
        this.tournaments = tournaments;
        this.memberships = memberships;
    }

    public Clan hostClan(Tournament t) {
        return clanAccess.clanById(t.hostClanId);
    }

    /** Loads a tournament visible to the caller (drafts only to its managers; suspended clans hidden). */
    public Tournament load(String id) {
        Tournament t = tournaments.findById(id == null ? "" : id).orElseThrow(() -> ApiException.notFound("Tournament"));
        Clan clan = hostClan(t);
        if ("DRAFT".equals(t.status) && !canManage(t, clan)) throw ApiException.notFound("Tournament");
        return t;
    }

    /** Tournament hosts, the host clan's owner and admins, and the super admin. */
    public boolean canManage(Tournament t, Clan hostClan) {
        String uid = CurrentUser.idOrNull();
        if (uid == null) return false;
        if (CurrentUser.superAdmin()) return true;
        if (t.hostIds.contains(uid) && clanAccess.isMember(hostClan, uid)) return true;
        return clanAccess.isAdmin(hostClan, uid);
    }

    public void requireManage(Tournament t, Clan hostClan) {
        CurrentUser.requireId();
        if (!canManage(t, hostClan)) throw ApiException.forbidden();
    }

    /** Only the clan owner or super admin can mark a tournament rated. */
    public boolean canSetRated(Clan hostClan) {
        return clanAccess.callerIsOwner(hostClan);
    }

    /** Entry managers: the player; clan owner/admins/captains; subteam captains and its clan's owner/admins. */
    public boolean managesEntry(Entry e) {
        String uid = CurrentUser.idOrNull();
        if (uid == null || e == null) return false;
        if (CurrentUser.superAdmin()) return true;
        return switch (e.type) {
            case "PLAYER" -> uid.equals(e.refId);
            case "CLAN" -> clans.findById(e.refId).map(c -> clanAccess.isAdmin(c, uid) || clanAccess.isCaptainInClan(c, uid)).orElse(false);
            case "SUBTEAM" -> subteams.findById(e.refId).map(st -> st.captainIds.contains(uid)
                    || clans.findById(st.clanId).map(c -> clanAccess.isAdmin(c, uid)).orElse(false)).orElse(false);
            default -> false;
        };
    }

    /** User ids to notify about an entry (its managers). */
    public List<String> entryManagers(Entry e) {
        Set<String> out = new LinkedHashSet<>();
        switch (e.type) {
            case "PLAYER" -> out.add(e.refId);
            case "CLAN" -> clans.findById(e.refId).ifPresent(c -> {
                if (c.ownerId != null) out.add(c.ownerId);
                memberships.findByClanIdAndStatus(c.id, "ACTIVE").stream().filter(m -> m.has("ADMIN")).forEach(m -> out.add(m.userId));
                subteams.findByClanIdOrderByNameAsc(c.id).forEach(st -> out.addAll(st.captainIds));
            });
            case "SUBTEAM" -> subteams.findById(e.refId).ifPresent(st -> {
                out.addAll(st.captainIds);
                clans.findById(st.clanId).ifPresent(c -> {
                    if (c.ownerId != null) out.add(c.ownerId);
                    memberships.findByClanIdAndStatus(c.id, "ACTIVE").stream().filter(m -> m.has("ADMIN")).forEach(m -> out.add(m.userId));
                });
            });
            default -> { }
        }
        return new ArrayList<>(out);
    }

    /** Players eligible for an entry's roster. */
    public List<String> rosterPool(Entry e) {
        return switch (e.type) {
            case "PLAYER" -> List.of(e.refId);
            case "CLAN" -> memberships.findByClanIdAndStatus(e.refId, "ACTIVE").stream().map(m -> m.userId).toList();
            case "SUBTEAM" -> subteams.findById(e.refId)
                    .map(st -> memberships.findByClanIdAndSubteamIdAndStatus(st.clanId, st.id, "ACTIVE").stream().map(m -> m.userId).toList())
                    .orElse(List.of());
            default -> List.of();
        };
    }

    public Subteam subteam(String id) {
        return subteams.findById(id).orElseThrow(() -> ApiException.notFound("Subteam"));
    }
}
