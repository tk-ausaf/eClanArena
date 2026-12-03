package com.eclanarena.clan;

import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.fixtures.RoundLabels;
import com.eclanarena.leaderboard.LeaderboardService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.MembershipService;
import com.eclanarena.results.Match;
import com.eclanarena.subteam.SubteamService;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/clans")
public class ClanController {
    private final ClanService clans;
    private final MembershipService members;
    private final SubteamService subteams;
    private final LeaderboardService leaderboards;
    private final ClanAccess access;
    private final MongoTemplate mongo;
    private final Repos.EntryRepo entries;

    public ClanController(ClanService clans, MembershipService members, SubteamService subteams,
                          LeaderboardService leaderboards, ClanAccess access, MongoTemplate mongo, Repos.EntryRepo entries) {
        this.clans = clans;
        this.members = members;
        this.subteams = subteams;
        this.leaderboards = leaderboards;
        this.access = access;
        this.mongo = mongo;
        this.entries = entries;
    }

    // ---- clan ----

    @GetMapping
    public PageResponse<Dto.ClanSummary> list(@RequestParam(required = false) String q, @RequestParam(required = false) String sort,
                                              @RequestParam(required = false) Boolean accepting,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size,
                                              @RequestParam(required = false) Integer limit) {
        return clans.list(q, sort, accepting, page, size != null ? size : limit);
    }

    @GetMapping("/{slug}")
    public Dto.ClanDetail get(@PathVariable String slug) {
        return clans.detail(slug);
    }

    @PatchMapping("/{slug}")
    public Dto.ClanDetail update(@PathVariable String slug, @RequestBody ClanService.UpdateClan req) {
        return clans.update(slug, req);
    }

    @PostMapping("/{slug}/logo")
    public Dto.ClanDetail logo(@PathVariable String slug, @RequestPart("file") MultipartFile file) {
        return clans.uploadLogo(slug, file);
    }

    // ---- members ----

    @GetMapping("/{slug}/members")
    public PageResponse<Dto.Member> members(@PathVariable String slug, @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String subteam,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer size) {
        return members.list(slug, q, subteam, page, size);
    }

    @PostMapping("/{slug}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.Member addMember(@PathVariable String slug, @RequestBody MembershipService.AddMember req) {
        return members.addDirect(slug, req);
    }

    @PutMapping("/{slug}/members/{userId}/roles")
    public Dto.Member roles(@PathVariable String slug, @PathVariable String userId, @RequestBody MembershipService.RolesRequest req) {
        return members.setRoles(slug, userId, req);
    }

    @PutMapping("/{slug}/members/{userId}/subteam")
    public Dto.Member subteam(@PathVariable String slug, @PathVariable String userId,
                              @RequestBody MembershipService.SubteamAssign req) {
        return members.setSubteam(slug, userId, req);
    }

    @DeleteMapping("/{slug}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String slug, @PathVariable String userId) {
        members.remove(slug, userId);
    }

    @PostMapping("/{slug}/transfer-ownership")
    public Dto.ClanDetail transfer(@PathVariable String slug, @RequestBody MembershipService.TransferRequest req) {
        return clans.detail(members.transfer(slug, req));
    }

    // ---- join requests ----

    @PostMapping("/{slug}/join-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.JoinRequestDto join(@PathVariable String slug, @RequestBody(required = false) MembershipService.JoinRequestBody body) {
        return members.requestToJoin(slug, body);
    }

    @GetMapping("/{slug}/join-requests")
    public List<Dto.JoinRequestDto> joinRequests(@PathVariable String slug, @RequestParam(required = false) String status) {
        return members.listRequests(slug, status);
    }

    @PostMapping("/{slug}/join-requests/{id}/decision")
    public Dto.JoinRequestDto decide(@PathVariable String slug, @PathVariable String id, @RequestBody MembershipService.Decision d) {
        return members.decide(slug, id, d);
    }

    @DeleteMapping("/{slug}/join-requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String slug, @PathVariable String id) {
        members.withdraw(slug, id);
    }

    // ---- subteams ----

    @GetMapping("/{slug}/subteams")
    public List<Dto.SubteamDto> subteams(@PathVariable String slug) {
        return subteams.list(slug);
    }

    @PostMapping("/{slug}/subteams")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.SubteamDetail createSubteam(@PathVariable String slug, @RequestBody SubteamService.CreateSubteam req) {
        return subteams.create(slug, req);
    }

    @GetMapping("/{slug}/subteams/{team}")
    public Dto.SubteamDetail subteam(@PathVariable String slug, @PathVariable String team) {
        return subteams.detail(slug, team);
    }

    @PatchMapping("/{slug}/subteams/{team}")
    public Dto.SubteamDetail patchSubteam(@PathVariable String slug, @PathVariable String team,
                                          @RequestBody SubteamService.PatchSubteam req) {
        return subteams.patch(slug, team, req);
    }

    @PutMapping("/{slug}/subteams/{team}/members")
    public Dto.SubteamDetail subteamMembers(@PathVariable String slug, @PathVariable String team,
                                            @RequestBody SubteamService.MembersBody body) {
        return subteams.setMembers(slug, team, body);
    }

    @DeleteMapping("/{slug}/subteams/{team}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSubteam(@PathVariable String slug, @PathVariable String team) {
        subteams.delete(slug, team);
    }

    // ---- boards and results ----

    @GetMapping("/{slug}/leaderboards")
    public Dto.ClanLeaderboard leaderboards(@PathVariable String slug, @RequestParam(required = false) String type,
                                            @RequestParam(required = false) Integer top) {
        return leaderboards.clanBoard(slug, type, top);
    }

    /** Recent results of tournaments hosted by the clan. */
    @GetMapping("/{slug}/results")
    public List<Dto.RecentResult> results(@PathVariable String slug, @RequestParam(required = false) Integer limit) {
        Clan clan = access.clanBySlug(slug);
        int n = limit == null || limit <= 0 ? 5 : Math.min(limit, 50);
        List<Tournament> ts = mongo.find(Query.query(Criteria.where("hostClanId").is(clan.id).and("status").ne("DRAFT")), Tournament.class);
        if (ts.isEmpty()) return List.of();
        Map<String, Tournament> byId = new HashMap<>();
        ts.forEach(t -> byId.put(t.id, t));
        List<Match> ms = mongo.find(Query.query(Criteria.where("tournamentId").in(byId.keySet()).and("status").in("COMPLETED", "WALKOVER"))
                .with(Sort.by(Sort.Direction.DESC, "recordedAt")).limit(n), Match.class);
        List<String> entryIds = new ArrayList<>();
        ms.forEach(m -> {
            entryIds.add(m.homeEntryId);
            entryIds.add(m.awayEntryId);
        });
        Map<String, String> names = new HashMap<>();
        entries.findByIdIn(entryIds).forEach(e -> names.put(e.id, e.displayName));
        List<Dto.RecentResult> out = new ArrayList<>();
        for (Match m : ms) {
            Tournament t = byId.get(m.tournamentId);
            if (m.result == null || t == null) continue;
            out.add(new Dto.RecentResult(m.id, t.id, t.name, t.slug, clan.slug,
                    RoundLabels.shortLabel(m.stage, m.round, m.groupId, t.knockoutRounds),
                    names.getOrDefault(m.homeEntryId, "?"), names.getOrDefault(m.awayEntryId, "?"),
                    m.result.homeScore, m.result.awayScore, m.recordedAt));
        }
        return out;
    }

    @SuppressWarnings("unused")
    private static ApiException unused(Entry e) {
        return ApiException.notFound("x");
    }
}
