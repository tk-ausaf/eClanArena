package com.eclanarena.results;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.notification.NotificationService;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** KICKOFF_REMINDER: about an hour before an agreed kick-off, remind both sides' players and captains once. */
@Component
public class KickoffReminder {
    private final MongoTemplate mongo;
    private final Repos.EntryRepo entries;
    private final TournamentAccess access;
    private final NotificationService notifications;

    public KickoffReminder(MongoTemplate mongo, Repos.EntryRepo entries, TournamentAccess access,
                           NotificationService notifications) {
        this.mongo = mongo;
        this.entries = entries;
        this.access = access;
        this.notifications = notifications;
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 90_000)
    public void run() {
        Instant now = Instant.now();
        List<Match> due = mongo.find(Query.query(Criteria.where("status").is("SCHEDULED").and("kickoffReminderSent").ne(true)
                .and("scheduledAt").gt(now).lte(now.plus(Duration.ofMinutes(65)))), Match.class);
        for (Match m : due) {
            // claim the reminder first so a second instance or a slow run never sends it twice
            var claimed = mongo.updateFirst(Query.query(Criteria.where("_id").is(m.id).and("kickoffReminderSent").ne(true)),
                    Update.update("kickoffReminderSent", true), Match.class);
            if (claimed.getModifiedCount() == 0) continue;
            Tournament t = mongo.findById(m.tournamentId, Tournament.class);
            if (t == null || !"ONGOING".equals(t.status) || m.homeEntryId == null || m.awayEntryId == null) continue;
            Entry home = entries.findById(m.homeEntryId).orElse(null), away = entries.findById(m.awayEntryId).orElse(null);
            if (home == null || away == null) continue;
            Set<String> to = new LinkedHashSet<>();
            for (Entry e : List.of(home, away)) {
                to.addAll(access.entryManagers(e));
                if ("PLAYER".equals(e.type)) to.add(e.refId);
                else to.addAll(e.roster);
            }
            Clan clan = mongo.findById(t.hostClanId, Clan.class);
            notifications.notify(to, "KICKOFF_REMINDER",
                    "Kick-off within the hour: " + home.displayName + " vs " + away.displayName + " in " + t.name,
                    TournamentProgress.link(t, clan), Map.of("matchId", m.id, "scheduledAt", m.scheduledAt.toString()));
        }
    }
}
