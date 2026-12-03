package com.eclanarena.tournament;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.fixtures.RoundLabels;
import com.eclanarena.leaderboard.Standing;
import com.eclanarena.leaderboard.StandingsService;
import com.eclanarena.results.Match;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The tournament page in one call: config, standings, fixtures by round and the caller's own match. */
@Service
public class OverviewService {
    private final TournamentAccess access;
    private final TournamentViews views;
    private final TournamentService tournaments;
    private final StandingsService standings;
    private final Repos.MatchRepo matches;

    public OverviewService(TournamentAccess access, TournamentViews views, TournamentService tournaments,
                           StandingsService standings, Repos.MatchRepo matches) {
        this.access = access;
        this.views = views;
        this.tournaments = tournaments;
        this.standings = standings;
        this.matches = matches;
    }

    public static Comparator<Match> matchOrder(Tournament t) {
        return Comparator.comparingInt((Match m) -> overallRound(t, m))
                .thenComparing(m -> m.groupId == null ? "" : m.groupId)
                .thenComparing(m -> m.bracketSlot == null ? "" : slotKey(m.bracketSlot))
                .thenComparingInt(m -> m.leg);
    }

    private static String slotKey(String slot) {
        String[] p = slot.substring(1).split("-");
        return String.format("%03d-%05d", Integer.parseInt(p[0]), Integer.parseInt(p[1]));
    }

    public static int overallRound(Tournament t, Match m) {
        return "KNOCKOUT".equals(m.stage) ? t.groupRounds + m.round : m.round;
    }

    public List<Match> sortedMatches(Tournament t) {
        List<Match> ms = new ArrayList<>(matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id));
        ms.sort(matchOrder(t));
        return ms;
    }

    public Dto.Overview overview(String id) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        List<Match> ms = sortedMatches(t);
        TournamentViews.Ctx c = views.ctx(t, clan, ms);
        Dto.TournamentDto td = views.full(c, tournaments.canEnter(t, clan));
        List<Dto.EntryDto> es = c.entryById.values().stream()
                .filter(e -> e.accepted() || c.canManage || c.manages(e))
                .sorted(TournamentService.entryOrder()).map(e -> views.entry(c, e, false)).toList();
        return new Dto.Overview(td, tables(t, c), rounds(t, c, ms), myMatch(t, c, ms), es);
    }

    public List<Dto.StandingsTable> standings(String id) {
        Tournament t = access.load(id);
        return tables(t, views.ctx(t, access.hostClan(t)));
    }

    List<Dto.StandingsTable> tables(Tournament t, TournamentViews.Ctx c) {
        List<Dto.StandingsTable> out = new ArrayList<>();
        for (Standing s : standings.tables(t.id)) {
            List<Dto.StandingRowDto> rows = new ArrayList<>();
            int rank = 1;
            for (Standing.Row r : s.rows) {
                Entry e = c.entry(r.entryId);
                rows.add(new Dto.StandingRowDto(rank++, r.entryId, e == null ? "?" : e.displayName, c.logoByEntry.get(r.entryId),
                        r.played, r.won, r.drawn, r.lost, r.gamesFor, r.gamesAgainst, r.goalsFor, r.goalsAgainst, r.points, r.form));
            }
            out.add(new Dto.StandingsTable(s.groupId, rows));
        }
        return out;
    }

    List<Dto.RoundBlock> rounds(Tournament t, TournamentViews.Ctx c, List<Match> ms) {
        Map<String, List<Match>> blocks = new LinkedHashMap<>();
        for (Match m : ms) {
            String key = m.stage + "|" + (m.groupId == null ? "" : m.groupId) + "|" + m.round;
            blocks.computeIfAbsent(key, k -> new ArrayList<>()).add(m);
        }
        List<Dto.RoundBlock> out = new ArrayList<>();
        for (List<Match> b : blocks.values()) {
            Match first = b.get(0);
            List<Dto.MatchDto> dtos = b.stream().filter(m -> !"BYE".equals(m.status)).map(m -> views.match(c, m)).toList();
            if (dtos.isEmpty()) continue;
            out.add(new Dto.RoundBlock(first.stage, first.round, first.groupId, c.label(first), dtos));
        }
        return out;
    }

    /** The caller's next unplayed match, with their game slot from the lineup when known. */
    public Dto.MyMatch myMatch(Tournament t, TournamentViews.Ctx c, List<Match> ms) {
        String uid = CurrentUser.idOrNull();
        if (uid == null || !"ONGOING".equals(t.status)) return null;
        Entry mine = c.entryById.values().stream()
                .filter(e -> e.accepted() && (e.roster.contains(uid) || ("PLAYER".equals(e.type) && uid.equals(e.refId))))
                .findFirst().orElse(null);
        if (mine == null) return null;
        Match next = ms.stream()
                .filter(m -> "SCHEDULED".equals(m.status) && m.homeEntryId != null && m.awayEntryId != null
                        && (mine.id.equals(m.homeEntryId) || mine.id.equals(m.awayEntryId)))
                .findFirst().orElse(null);
        if (next == null) return null;
        return myMatchDto(t, c, next, mine, uid);
    }

    public Dto.MyMatch myMatchDto(Tournament t, TournamentViews.Ctx c, Match m, Entry mine, String uid) {
        boolean home = mine.id.equals(m.homeEntryId);
        Dto.MatchDto dto = views.match(c, m);
        Integer order = null;
        Dto.UserLite opponent = null;
        if (t.isPlayer()) {
            order = 1;
            Entry other = c.entry(home ? m.awayEntryId : m.homeEntryId);
            opponent = other == null ? null : c.user(other.refId);
        } else {
            Dto.LineupDto mineL = home ? dto.lineups().home() : dto.lineups().away();
            Dto.LineupDto theirs = home ? dto.lineups().away() : dto.lineups().home();
            if (mineL != null) {
                for (int i = 0; i < mineL.starters().size(); i++) {
                    if (Objects.equals(mineL.starters().get(i).id(), uid)) order = i + 1;
                }
                if (order != null && theirs != null && theirs.starters().size() >= order) opponent = theirs.starters().get(order - 1);
            }
        }
        return new Dto.MyMatch(dto, new Dto.TournamentRef(t.id, t.slug, t.name, c.clan.slug), home ? "HOME" : "AWAY", order, opponent);
    }

    public Dto.BracketDto bracket(String id) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        List<Match> ko = sortedMatches(t).stream().filter(m -> "KNOCKOUT".equals(m.stage)).toList();
        TournamentViews.Ctx c = views.ctx(t, clan, ko);
        Map<Integer, Map<String, List<Match>>> byRound = new LinkedHashMap<>();
        for (Match m : ko) byRound.computeIfAbsent(m.round, k -> new LinkedHashMap<>()).computeIfAbsent(m.bracketSlot, k -> new ArrayList<>()).add(m);
        List<Dto.BracketRound> rounds = new ArrayList<>();
        for (var r : byRound.entrySet()) {
            List<Dto.BracketTie> ties = new ArrayList<>();
            for (var tie : r.getValue().entrySet()) {
                List<Match> legs = tie.getValue();
                Match first = legs.get(0);
                Match last = legs.get(legs.size() - 1);
                String h = first.homeEntryId, a = first.awayEntryId;
                boolean bye = "BYE".equals(first.status);
                Integer hs = null, as = null;
                for (Match m : legs) {
                    if (m.result == null || "BYE".equals(m.status)) continue;
                    boolean straight = Objects.equals(m.homeEntryId, h);
                    hs = (hs == null ? 0 : hs) + (straight ? m.result.homeScore : m.result.awayScore);
                    as = (as == null ? 0 : as) + (straight ? m.result.awayScore : m.result.homeScore);
                }
                String winner = last.result == null ? null : last.result.winnerEntryId;
                ties.add(new Dto.BracketTie(tie.getKey(), side(c, h, hs, bye), a == null ? null : side(c, a, as, false), winner,
                        legs.stream().map(m -> m.id).toList()));
            }
            rounds.add(new Dto.BracketRound(r.getKey(), RoundLabels.knockout(r.getKey(), t.knockoutRounds), ties));
        }
        return new Dto.BracketDto(rounds);
    }

    private static Dto.BracketSide side(TournamentViews.Ctx c, String entryId, Integer score, boolean bye) {
        if (entryId == null) return null;
        Entry e = c.entry(entryId);
        return new Dto.BracketSide(entryId, e == null ? "?" : e.displayName, score, bye);
    }
}
