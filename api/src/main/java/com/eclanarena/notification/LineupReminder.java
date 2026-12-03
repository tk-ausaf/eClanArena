package com.eclanarena.notification;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.results.Match;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.tournament.TournamentAccess;
import com.eclanarena.tournament.TournamentProgress;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** LINEUP_DUE: 24 hours before a deadline, nudge captains and admins of sides without a lineup. */
@Component
public class LineupReminder {
    private final MongoTemplate mongo;
    private final Repos.EntryRepo entries;
    private final TournamentAccess access;
    private final NotificationService notifications;

    public LineupReminder(MongoTemplate mongo, Repos.EntryRepo entries, TournamentAccess access,
                          NotificationService notifications) {
        this.mongo = mongo;
        this.entries = entries;
        this.access = access;
        this.notifications = notifications;
    }

    @Scheduled(fixedDelay = 900_000, initialDelay = 60_000)
    public void run() {
        Instant now = Instant.now();
        List<Match> due = mongo.find(Query.query(Criteria.where("status").is("SCHEDULED").and("lineupReminderSent").ne(true)
                .and("deadline").gt(now).lte(now.plus(Duration.ofHours(24)))), Match.class);
        for (Match m : due) {
            Tournament t = mongo.findById(m.tournamentId, Tournament.class);
            mongo.updateFirst(Query.query(Criteria.where("_id").is(m.id)), Update.update("lineupReminderSent", true), Match.class);
            if (t == null || t.isPlayer() || !"ONGOING".equals(t.status) || m.homeEntryId == null || m.awayEntryId == null) continue;
            Clan clan = mongo.findById(t.hostClanId, Clan.class);
            String link = TournamentProgress.link(t, clan) + "/matches/" + m.id + "/lineup";
            if (m.lineups.home == null) remind(m.homeEntryId, t, link, m);
            if (m.lineups.away == null) remind(m.awayEntryId, t, link, m);
        }
    }

    private void remind(String entryId, Tournament t, String link, Match m) {
        Entry e = entries.findById(entryId).orElse(null);
        if (e == null) return;
        notifications.notify(access.entryManagers(e), "LINEUP_DUE",
                "Lineup due within 24 hours for " + e.displayName + " in " + t.name, link, Map.of("matchId", m.id));
    }
}
