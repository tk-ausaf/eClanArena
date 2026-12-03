package com.eclanarena.results;

import com.eclanarena.common.Repos;
import com.eclanarena.fixtures.FixtureService;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Knockout advancement: the winner of each tie moves into nextSlot; losers are eliminated. */
@Service
public class BracketService {
    private final Repos.MatchRepo matches;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    private final ApplicationEventPublisher events;

    public BracketService(Repos.MatchRepo matches, Repos.TournamentRepo tournaments, Repos.EntryRepo entries,
                          ApplicationEventPublisher events) {
        this.matches = matches;
        this.tournaments = tournaments;
        this.entries = entries;
        this.events = events;
    }

    /** A voided tie still has an occupant moving on, so it counts as decided like a played one. */
    private static boolean decided(Match m) {
        return m.hasResult() || "VOID".equals(m.status);
    }

    public List<Match> tie(String tournamentId, String slot) {
        List<Match> legs = new ArrayList<>(matches.findByTournamentIdAndBracketSlot(tournamentId, slot));
        legs.sort(Comparator.comparingInt(m -> m.leg));
        return legs;
    }

    /** The match whose result decides a tie (the last leg). */
    public static Match deciding(List<Match> legs) {
        return legs.isEmpty() ? null : legs.get(legs.size() - 1);
    }

    public boolean decidesTie(Match m) {
        if (!"KNOCKOUT".equals(m.stage)) return false;
        List<Match> legs = tie(m.tournamentId, m.bracketSlot);
        return deciding(legs) != null && Objects.equals(deciding(legs).id, m.id);
    }

    /** True when the tie after this one already has a played result. */
    public boolean nextRoundPlayed(Match m) {
        if (!"KNOCKOUT".equals(m.stage) || m.nextSlot == null) return false;
        return tie(m.tournamentId, m.nextSlot).stream().anyMatch(x -> decided(x) && !"BYE".equals(x.status));
    }

    @EventListener
    @Order(10)
    public void onResult(MatchResultRecorded e) {
        Match m = matches.findById(e.matchId()).orElse(null);
        if (m == null || !"KNOCKOUT".equals(m.stage) || !decidesTie(m)) return;
        Tournament t = tournaments.findById(e.tournamentId()).orElse(null);
        if (t == null) return;
        place(t, m);
    }

    /** Places the tie winner into the next round; clears downstream results if the occupant changed. */
    public void place(Tournament t, Match deciding) {
        if (deciding.result == null || deciding.result.winnerEntryId == null) return;
        String winner = deciding.result.winnerEntryId;
        String loser = winner.equals(deciding.homeEntryId) ? deciding.awayEntryId : deciding.homeEntryId;
        setStatus(winner, "ACCEPTED");
        if (loser != null) setStatus(loser, "ELIMINATED");
        if (deciding.nextSlot == null) return;
        for (Match next : tie(t.id, deciding.nextSlot)) {
            boolean firstLeg = next.leg == 1;
            boolean home = "HOME".equals(deciding.nextSide) == firstLeg;
            String current = home ? next.homeEntryId : next.awayEntryId;
            if (Objects.equals(current, winner)) continue;
            if (home) next.homeEntryId = winner;
            else next.awayEntryId = winner;
            if (decided(next)) clear(t, next);
            // a fresh pairing needs fresh lineups for the changed side
            if (home) next.lineups.home = null;
            else next.lineups.away = null;
            matches.save(next);
        }
    }

    /** Removes a result that no longer stands and cascades down the bracket. */
    private void clear(Tournament t, Match m) {
        String oldWinner = m.result == null ? null : m.result.winnerEntryId;
        boolean counted = m.counts();
        java.time.Instant playedAt = m.playedAt;
        m.status = "SCHEDULED";
        m.result = null;
        m.games = new ArrayList<>();
        m.approval = null;
        m.approvedBy = null;
        m.approvedAt = null;
        m.dispute = null;
        m.voided = null;
        m.recordedAt = null;
        m.recordedBy = null;
        m.playedAt = null;
        if (m.nextSlot != null && oldWinner != null) {
            for (Match next : tie(t.id, m.nextSlot)) {
                boolean home = "HOME".equals(m.nextSide) == (next.leg == 1);
                if (home && oldWinner.equals(next.homeEntryId)) next.homeEntryId = null;
                if (!home && oldWinner.equals(next.awayEntryId)) next.awayEntryId = null;
                if (decided(next)) clear(t, next);
                matches.save(next);
            }
            setStatus(oldWinner, "ACCEPTED");
        }
        // an approved result that no longer stands must leave Elo and progress too
        if (counted) events.publishEvent(new MatchResultFinalized(t.id, m.id, playedAt));
    }

    /** At lock time: move every round-one bye straight into round two. */
    public void advanceByes(Tournament t) {
        for (Match m : matches.findByTournamentIdAndStage(t.id, "KNOCKOUT")) {
            if ("BYE".equals(m.status)) place(t, m);
        }
    }

    private void setStatus(String entryId, String status) {
        entries.findById(entryId).ifPresent(e -> {
            if ("ACCEPTED".equals(e.status) || "ELIMINATED".equals(e.status)) {
                if (!status.equals(e.status)) {
                    e.status = status;
                    entries.save(e);
                }
            }
        });
    }

    /** Number of legs for this match's tie. */
    public static int legs(Tournament t, Match m) {
        return FixtureService.legsFor(t, m.round);
    }

    @SuppressWarnings("unused")
    private static boolean accepted(Entry e) {
        return e.accepted();
    }
}
