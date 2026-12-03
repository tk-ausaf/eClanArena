package com.eclanarena.export;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.config.AppProperties;
import com.eclanarena.leaderboard.Standing;
import com.eclanarena.leaderboard.StandingsService;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.OverviewService;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentAccess;
import com.eclanarena.tournament.TournamentViews;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Copy-ready text for WhatsApp and Telegram: *bold* and plain line breaks, no tables (monospace alignment
 * breaks on phones). Times use the host clan's time zone. Every message ends with the tournament link.
 */
@Service
public class ExportService {
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a z", Locale.ENGLISH);

    private final TournamentAccess access;
    private final TournamentViews views;
    private final OverviewService overview;
    private final StandingsService standings;
    private final AppProperties props;

    public ExportService(TournamentAccess access, TournamentViews views, OverviewService overview,
                         StandingsService standings, AppProperties props) {
        this.access = access;
        this.views = views;
        this.overview = overview;
        this.standings = standings;
        this.props = props;
    }

    public Dto.ExportText export(String id, String type, Integer round) {
        Tournament t = access.load(id);
        Clan clan = access.hostClan(t);
        access.requireManage(t, clan);
        List<Match> ms = overview.sortedMatches(t).stream().filter(m -> !"BYE".equals(m.status)).toList();
        TournamentViews.Ctx c = views.ctx(t, clan, ms);
        String url = props.displayHost() + "/" + clan.slug + "/tournaments/" + t.slug;
        String fullUrl = props.baseUrl() + "/" + clan.slug + "/tournaments/" + t.slug;
        String kind = type == null ? "fixtures" : type;
        return switch (kind) {
            case "fixtures" -> {
                int r = round != null ? round : currentRound(t, ms);
                yield new Dto.ExportText("fixtures", r, fixtures(t, clan, c, ms, r, url), fullUrl);
            }
            case "results" -> {
                int r = round != null ? round : lastPlayedRound(t, ms);
                yield new Dto.ExportText("results", r, results(t, c, ms, r, url), fullUrl);
            }
            case "standings" -> new Dto.ExportText("standings", round, standingsText(t, c, ms, url), fullUrl);
            default -> throw ApiException.validation("Type must be fixtures, results or standings.");
        };
    }

    private static List<Match> inRound(Tournament t, List<Match> ms, int round) {
        return ms.stream().filter(m -> OverviewService.overallRound(t, m) == round).toList();
    }

    private static int currentRound(Tournament t, List<Match> ms) {
        return ms.stream().filter(m -> "SCHEDULED".equals(m.status)).mapToInt(m -> OverviewService.overallRound(t, m))
                .min().orElse(ms.stream().mapToInt(m -> OverviewService.overallRound(t, m)).max().orElse(1));
    }

    private static int lastPlayedRound(Tournament t, List<Match> ms) {
        return ms.stream().filter(Match::hasResult).mapToInt(m -> OverviewService.overallRound(t, m)).max().orElse(1);
    }

    private static String roundTitle(TournamentViews.Ctx c, List<Match> roundMatches, int round) {
        if (roundMatches.isEmpty()) return "Round " + round;
        Match m = roundMatches.get(0);
        return "GROUP".equals(m.stage) ? "Round " + m.round : c.label(m);
    }

    private String fixtures(Tournament t, Clan clan, TournamentViews.Ctx c, List<Match> ms, int round, String url) {
        List<Match> rm = inRound(t, ms, round);
        StringBuilder sb = new StringBuilder();
        sb.append('*').append(t.name).append("* - ").append(roundTitle(c, rm, round)).append(" fixtures\n");
        Instant deadline = rm.stream().map(m -> m.deadline).filter(Objects::nonNull).min(Instant::compareTo).orElse(null);
        if (deadline != null) {
            ZoneId zone = ZoneId.of(clan.timezone == null ? "UTC" : clan.timezone);
            sb.append("Deadline: ").append(DEADLINE.format(deadline.atZone(zone))).append('\n');
        }
        String group = null;
        for (Match m : rm) {
            if (m.groupId != null && !m.groupId.equals(group)) {
                group = m.groupId;
                sb.append("\n_Group ").append(group).append("_");
            }
            sb.append("\n*").append(name(c, m.homeEntryId)).append(" vs ").append(name(c, m.awayEntryId)).append("*");
            if (m.hasResult() && m.result != null) {
                sb.append(" (played ").append(m.result.homeScore).append('-').append(m.result.awayScore).append(')');
            }
            sb.append('\n');
            if (t.isPlayer() || m.hasResult()) continue;
            if (m.lineups.home != null && m.lineups.away != null) {
                List<String> hs = m.lineups.home.starters, as = m.lineups.away.starters;
                for (int i = 0; i < Math.min(hs.size(), as.size()); i++) {
                    sb.append("  ").append(i + 1).append(". ").append(player(c, hs.get(i))).append(" vs ").append(player(c, as.get(i))).append('\n');
                }
            } else {
                sb.append("  (lineups pending)\n");
            }
        }
        sb.append("\nTable and details:\n").append(url);
        return sb.toString();
    }

    private String results(Tournament t, TournamentViews.Ctx c, List<Match> ms, int round, String url) {
        List<Match> rm = inRound(t, ms, round).stream().filter(Match::hasResult).toList();
        StringBuilder sb = new StringBuilder();
        sb.append('*').append(t.name).append("* - ").append(roundTitle(c, inRound(t, ms, round), round)).append(" results\n");
        for (Match m : rm) {
            sb.append("\n*").append(name(c, m.homeEntryId)).append(' ').append(m.result.homeScore).append(" - ")
                    .append(m.result.awayScore).append(' ').append(name(c, m.awayEntryId)).append("*");
            if ("WALKOVER".equals(m.status)) sb.append(" (walkover)");
            sb.append('\n');
            if (!t.isPlayer()) {
                for (Match.Game g : m.games) {
                    sb.append("  ").append(g.decider ? "Decider" : "G" + g.order).append(": ").append(player(c, g.homePlayerId))
                            .append(' ').append(g.homeGoals).append('-').append(g.awayGoals).append(' ')
                            .append(player(c, g.awayPlayerId)).append('\n');
                }
            }
            if (m.result.tieBreakNote != null && "HOST_DECIDES".equals(m.result.decidedBy)) {
                sb.append("  Host decision: ").append(m.result.tieBreakNote).append('\n');
            }
        }
        if (rm.isEmpty()) sb.append("\nNo results yet.\n");
        sb.append('\n').append(url);
        return sb.toString();
    }

    private String standingsText(Tournament t, TournamentViews.Ctx c, List<Match> ms, String url) {
        int after = ms.stream().filter(m -> !"KNOCKOUT".equals(m.stage) && m.hasResult()).mapToInt(m -> m.round).max().orElse(0);
        StringBuilder sb = new StringBuilder();
        sb.append('*').append(t.name).append("* - Standings").append(after > 0 ? " after round " + after : "").append('\n');
        List<Standing> tables = standings.tables(t.id);
        if (tables.isEmpty()) sb.append("\nNo table for knockout tournaments.\n");
        for (Standing s : tables) {
            if (s.groupId != null) sb.append("\n_Group ").append(s.groupId).append("_");
            sb.append('\n');
            int rank = 1;
            for (Standing.Row r : s.rows) {
                sb.append(rank++).append(". ").append(name(c, r.entryId)).append(" - ").append(r.points).append(" pts\n");
            }
        }
        sb.append('\n').append(url);
        return sb.toString();
    }

    private static String name(TournamentViews.Ctx c, String entryId) {
        Entry e = c.entry(entryId);
        return e == null ? "TBD" : e.displayName;
    }

    private static String player(TournamentViews.Ctx c, String userId) {
        Dto.UserLite u = c.user(userId);
        return u == null ? "?" : u.displayName();
    }

    @SuppressWarnings("unused")
    private static List<String> lines() {
        return new ArrayList<>();
    }
}
