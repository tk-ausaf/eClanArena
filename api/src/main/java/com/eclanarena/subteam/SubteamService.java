package com.eclanarena.subteam;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.common.Views;
import com.eclanarena.fixtures.RoundLabels;
import com.eclanarena.leaderboard.Standing;
import com.eclanarena.leaderboard.StandingsService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.Membership;
import com.eclanarena.membership.MembershipService;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.User;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class SubteamService {
    private final Repos.SubteamRepo subteams;
    private final Repos.MembershipRepo memberships;
    private final Repos.EntryRepo entries;
    private final Repos.TournamentRepo tournaments;
    private final Repos.ClanRepo clans;
    private final ClanAccess access;
    private final MembershipService membershipService;
    private final StandingsService standings;
    private final Views views;
    private final MongoTemplate mongo;

    public SubteamService(Repos.SubteamRepo subteams, Repos.MembershipRepo memberships, Repos.EntryRepo entries,
                          Repos.TournamentRepo tournaments, Repos.ClanRepo clans, ClanAccess access,
                          MembershipService membershipService, StandingsService standings, Views views, MongoTemplate mongo) {
        this.subteams = subteams;
        this.memberships = memberships;
        this.entries = entries;
        this.tournaments = tournaments;
        this.clans = clans;
        this.access = access;
        this.membershipService = membershipService;
        this.standings = standings;
        this.views = views;
        this.mongo = mongo;
    }

    private Subteam find(Clan clan, String team) {
        return subteams.findByClanIdAndSlug(clan.id, team)
                .or(() -> subteams.findById(team).filter(t -> t.clanId.equals(clan.id)))
                .orElseThrow(() -> ApiException.notFound("Subteam"));
    }

    public List<Dto.SubteamDto> list(String slug) {
        Clan clan = access.clanBySlug(slug);
        List<Subteam> teams = subteams.findByClanIdOrderByNameAsc(clan.id);
        List<Membership> ms = memberships.findByClanIdAndStatus(clan.id, "ACTIVE");
        Map<String, User> us = views.usersById(ms.stream().map(m -> m.userId).toList());
        Set<String> captainIds = new LinkedHashSet<>();
        teams.forEach(t -> captainIds.addAll(t.captainIds));
        Map<String, Dto.UserLite> caps = views.liteById(captainIds);
        return teams.stream().map(t -> {
            List<User> members = ms.stream().filter(m -> t.id.equals(m.subteamId)).map(m -> us.get(m.userId)).filter(Objects::nonNull).toList();
            return dto(t, members, caps);
        }).toList();
    }

    private Dto.SubteamDto dto(Subteam t, List<User> members, Map<String, Dto.UserLite> caps) {
        Integer avg = members.isEmpty() ? null
                : (int) Math.round(members.stream().mapToDouble(u -> u.elo == null ? 1200 : u.elo.rating).average().orElse(1200));
        return new Dto.SubteamDto(t.id, t.clanId, t.name, t.slug, t.captainIds.stream().map(caps::get).filter(Objects::nonNull).toList(),
                members.size(), avg);
    }

    public Dto.SubteamDetail detail(String slug, String team) {
        Clan clan = access.clanBySlug(slug);
        Subteam t = find(clan, team);
        List<Membership> ms = memberships.findByClanIdAndSubteamIdAndStatus(clan.id, t.id, "ACTIVE");
        Map<String, User> us = views.usersById(ms.stream().map(m -> m.userId).toList());
        List<Dto.Member> members = new ArrayList<>();
        for (Membership m : ms) {
            User u = us.get(m.userId);
            if (u != null) members.add(membershipService.member(clan, m, u, t, t.captainIds.contains(u.id)));
        }
        members.sort((a, b) -> Integer.compare(b.elo(), a.elo()));
        Dto.SubteamDto base = dto(t, new ArrayList<>(us.values()), views.liteById(t.captainIds));

        // record and tournaments from SUBTEAM entries
        List<Entry> es = entries.findByTypeAndRefIdIn("SUBTEAM", List.of(t.id));
        int p = 0, w = 0, d = 0, l = 0;
        List<Dto.SubteamTournament> ts = new ArrayList<>();
        for (Entry e : es) {
            if (!e.accepted()) continue;
            Tournament tour = tournaments.findById(e.tournamentId).orElse(null);
            if (tour == null || "DRAFT".equals(tour.status)) continue;
            List<Match> played = mongo.find(Query.query(Criteria.where("tournamentId").is(tour.id)
                    .and("status").in("COMPLETED", "WALKOVER")
                    .orOperator(Criteria.where("homeEntryId").is(e.id), Criteria.where("awayEntryId").is(e.id))), Match.class);
            for (Match m : played) {
                if (m.result == null) continue;
                boolean home = e.id.equals(m.homeEntryId);
                int mine = home ? m.result.homeScore : m.result.awayScore, theirs = home ? m.result.awayScore : m.result.homeScore;
                p++;
                if (mine > theirs) w++;
                else if (mine < theirs) l++;
                else d++;
            }
            Clan host = clans.findById(tour.hostClanId).orElse(null);
            ts.add(new Dto.SubteamTournament(tour.id, tour.slug, tour.name, host == null ? null : host.slug, tour.status,
                    standing(tour, e)));
        }
        String uid = CurrentUser.idOrNull();
        boolean canRoster = access.callerCanManage(clan) || (uid != null && t.captainIds.contains(uid));
        return new Dto.SubteamDetail(base.id(), base.clanId(), base.name(), base.slug(), base.captains(), members.size(),
                base.avgElo(), members, new Dto.PlayerRecord(p, w, d, l), ts, canRoster);
    }

    /** "Winner", "Runner-up", "Group A, 2nd", "League, 1st", "Quarter-finals", "Registered". */
    private String standing(Tournament t, Entry e) {
        if (e.id.equals(t.winnerEntryId)) return "Winner";
        if (e.id.equals(t.runnerUpEntryId)) return "Runner-up";
        if (Set.of("DRAFT", "REGISTRATION", "LOCKED").contains(t.status)) return "Registered";
        boolean inKnockout = mongo.exists(Query.query(Criteria.where("tournamentId").is(t.id).and("stage").is("KNOCKOUT")
                .orOperator(Criteria.where("homeEntryId").is(e.id), Criteria.where("awayEntryId").is(e.id))), Match.class);
        if (inKnockout) {
            List<Match> ko = mongo.find(Query.query(Criteria.where("tournamentId").is(t.id).and("stage").is("KNOCKOUT")
                    .orOperator(Criteria.where("homeEntryId").is(e.id), Criteria.where("awayEntryId").is(e.id))), Match.class);
            int furthest = ko.stream().mapToInt(m -> m.round).max().orElse(1);
            return RoundLabels.knockout(furthest, t.knockoutRounds);
        }
        for (Standing s : standings.tables(t.id)) {
            for (int i = 0; i < s.rows.size(); i++) {
                if (s.rows.get(i).entryId.equals(e.id)) {
                    return (s.groupId == null ? "League" : "Group " + s.groupId) + ", " + RoundLabels.ordinal(i + 1);
                }
            }
        }
        return t.status.charAt(0) + t.status.substring(1).toLowerCase();
    }

    public record CreateSubteam(String name, List<String> captainIds, List<String> memberIds) {}

    @Transactional
    public Dto.SubteamDetail create(String slug, CreateSubteam req) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        String name = req.name() == null ? "" : req.name().trim();
        if (name.isEmpty() || name.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "Name is 1-40 characters.", "name");
        String s = Slugs.slugify(name);
        if (s.isEmpty()) s = "team";
        String base = s;
        int n = 2;
        while (subteams.existsByClanIdAndSlug(clan.id, s)) s = base + "-" + n++;
        Subteam t = new Subteam();
        t.clanId = clan.id;
        t.name = name;
        t.slug = s;
        t.createdAt = Instant.now();
        subteams.save(t);
        Set<String> members = new LinkedHashSet<>(req.memberIds() == null ? List.of() : req.memberIds());
        if (req.captainIds() != null) members.addAll(req.captainIds());
        setMembersInternal(clan, t, new ArrayList<>(members));
        if (req.captainIds() != null) setCaptains(clan, t, req.captainIds());
        return detail(slug, t.slug);
    }

    public record PatchSubteam(String name, List<String> captainIds) {}

    @Transactional
    public Dto.SubteamDetail patch(String slug, String team, PatchSubteam req) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        Subteam t = find(clan, team);
        if (req.name() != null) {
            String name = req.name().trim();
            if (name.isEmpty() || name.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "Name is 1-40 characters.", "name");
            t.name = name;
            subteams.save(t);
        }
        if (req.captainIds() != null) setCaptains(clan, t, req.captainIds());
        return detail(slug, t.slug);
    }

    /** Captains must be clan members; they are moved into this subteam if needed. */
    private void setCaptains(Clan clan, Subteam t, List<String> captainIds) {
        List<String> caps = new ArrayList<>(new LinkedHashSet<>(captainIds));
        for (String c : caps) {
            Membership m = memberships.findByClanIdAndUserId(clan.id, c).filter(Membership::active)
                    .orElseThrow(() -> ApiException.unprocessable("VALIDATION_FAILED", "Captains must be clan members.", "captainIds"));
            if (!t.id.equals(m.subteamId)) membershipService.moveToSubteam(clan, m, t.id);
        }
        Subteam fresh = subteams.findById(t.id).orElse(t);
        fresh.captainIds = caps;
        subteams.save(fresh);
        caps.forEach(c -> access.evict(clan.id, c));
    }

    public record MembersBody(List<String> memberIds) {}

    @Transactional
    public Dto.SubteamDetail setMembers(String slug, String team, MembersBody body) {
        Clan clan = access.clanBySlug(slug);
        Subteam t = find(clan, team);
        String uid = CurrentUser.requireId();
        if (!access.callerCanManage(clan) && !t.captainIds.contains(uid)) throw ApiException.forbidden();
        setMembersInternal(clan, t, body.memberIds() == null ? List.of() : body.memberIds());
        return detail(slug, t.slug);
    }

    private void setMembersInternal(Clan clan, Subteam t, List<String> memberIds) {
        Set<String> wanted = new LinkedHashSet<>(memberIds);
        for (Membership m : memberships.findByClanIdAndSubteamIdAndStatus(clan.id, t.id, "ACTIVE")) {
            if (!wanted.contains(m.userId)) membershipService.moveToSubteam(clan, m, null);
        }
        for (String id : wanted) {
            Membership m = memberships.findByClanIdAndUserId(clan.id, id).filter(Membership::active)
                    .orElseThrow(() -> ApiException.unprocessable("VALIDATION_FAILED", "Players must be clan members.", "memberIds"));
            if (!t.id.equals(m.subteamId)) membershipService.moveToSubteam(clan, m, t.id);
        }
    }

    @Transactional
    public void delete(String slug, String team) {
        Clan clan = access.clanBySlug(slug);
        access.requireManage(clan);
        Subteam t = find(clan, team);
        for (Entry e : entries.findByTypeAndRefIdIn("SUBTEAM", List.of(t.id))) {
            Tournament tour = tournaments.findById(e.tournamentId).orElse(null);
            if (tour != null && Set.of("REGISTRATION", "LOCKED", "ONGOING").contains(tour.status)
                    && Set.of("PENDING", "ACCEPTED").contains(e.status)) {
                throw ApiException.conflict("SUBTEAM_IN_USE", "This subteam is in an active tournament and can't be deleted.");
            }
        }
        for (Membership m : memberships.findByClanIdAndSubteamIdAndStatus(clan.id, t.id, "ACTIVE")) {
            m.subteamId = null;
            memberships.save(m);
        }
        subteams.delete(t);
    }

    @SuppressWarnings("unused")
    private Map<String, String> none() {
        return new HashMap<>();
    }
}
