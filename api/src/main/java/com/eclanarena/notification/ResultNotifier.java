package com.eclanarena.notification;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResultRecorded;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentProgress;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Tells the players of a match that its result was recorded or edited. */
@Component
public class ResultNotifier {
    private final Repos.MatchRepo matches;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    private final Repos.ClanRepo clans;
    private final NotificationService notifications;

    public ResultNotifier(Repos.MatchRepo matches, Repos.TournamentRepo tournaments, Repos.EntryRepo entries,
                          Repos.ClanRepo clans, NotificationService notifications) {
        this.matches = matches;
        this.tournaments = tournaments;
        this.entries = entries;
        this.clans = clans;
        this.notifications = notifications;
    }

    @EventListener
    @Order(60)
    public void onResult(MatchResultRecorded e) {
        if (!e.sendNotifications()) return;
        Match m = matches.findById(e.matchId()).orElse(null);
        Tournament t = tournaments.findById(e.tournamentId()).orElse(null);
        if (m == null || t == null || m.result == null || m.homeEntryId == null || m.awayEntryId == null) return;
        Entry home = entries.findById(m.homeEntryId).orElse(null), away = entries.findById(m.awayEntryId).orElse(null);
        if (home == null || away == null) return;
        Set<String> players = new LinkedHashSet<>();
        for (Entry x : new Entry[]{home, away}) {
            if ("PLAYER".equals(x.type)) players.add(x.refId);
        }
        m.games.forEach(g -> {
            players.add(g.homePlayerId);
            players.add(g.awayPlayerId);
        });
        if (m.games.isEmpty() && !t.isPlayer()) {
            players.addAll(home.roster);
            players.addAll(away.roster);
        }
        Clan clan = clans.findById(t.hostClanId).orElse(null);
        String text = (e.edit() ? "Result edited: " : "Result recorded: ") + home.displayName + " " + m.result.homeScore
                + "-" + m.result.awayScore + " " + away.displayName;
        notifications.notify(players, e.edit() ? "RESULT_EDITED" : "RESULT_RECORDED", text,
                TournamentProgress.link(t, clan), Map.of("matchId", m.id, "tournamentId", t.id));
    }
}
