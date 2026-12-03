package com.eclanarena.config;

import com.eclanarena.clan.Clan;
import com.eclanarena.clan.ClanService;
import com.eclanarena.common.Repos;
import com.eclanarena.fixtures.FixtureService;
import com.eclanarena.membership.Membership;
import com.eclanarena.results.Match;
import com.eclanarena.results.MatchResolver;
import com.eclanarena.results.MatchResultFinalized;
import com.eclanarena.results.MatchResultRecorded;
import com.eclanarena.subteam.Subteam;
import com.eclanarena.tournament.Entry;
import com.eclanarena.tournament.Tournament;
import com.eclanarena.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Local development data (SEED_DEMO_DATA=true): 5 clans with members, two subteams, an ongoing clan league
 * with round one played, and a single player knockout open for registration. Runs only on an empty database.
 * Demo accounts use the password from SEED_PASSWORD (default "demo1234"); never enable this in production.
 */
@Component
public class DemoSeeder {
    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private final AppProperties props;
    private final Repos.UserRepo users;
    private final Repos.ClanRepo clans;
    private final Repos.MembershipRepo memberships;
    private final Repos.SubteamRepo subteams;
    private final Repos.TournamentRepo tournaments;
    private final Repos.EntryRepo entries;
    private final Repos.MatchRepo matches;
    private final FixtureService fixtures;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;
    private final Environment env;

    public DemoSeeder(AppProperties props, Repos.UserRepo users, Repos.ClanRepo clans, Repos.MembershipRepo memberships,
                      Repos.SubteamRepo subteams, Repos.TournamentRepo tournaments, Repos.EntryRepo entries,
                      Repos.MatchRepo matches, FixtureService fixtures, PasswordEncoder encoder,
                      ApplicationEventPublisher events, Environment env) {
        this.props = props;
        this.users = users;
        this.clans = clans;
        this.memberships = memberships;
        this.subteams = subteams;
        this.tournaments = tournaments;
        this.entries = entries;
        this.matches = matches;
        this.fixtures = fixtures;
        this.encoder = encoder;
        this.events = events;
        this.env = env;
    }

    private record ClanSeed(String slug, String name, String primary, String secondary, String bio, String[] players) {}

    @EventListener(ApplicationReadyEvent.class)
    @Order(20)
    public void seed() {
        if (!props.seed()) return;
        if (props.looksLikeProduction() && !"true".equalsIgnoreCase(env.getProperty("SEED_ALLOW_PUBLIC_HOST"))) {
            log.error("SEED_DEMO_DATA is ignored because PUBLIC_URL ({}) is a public https site. Demo accounts share a "
                    + "known password. Set SEED_ALLOW_PUBLIC_HOST=true only for a throwaway staging host.", props.baseUrl());
            return;
        }
        if (clans.count() > 0) return;
        log.warn("Seeding demo data (SEED_DEMO_DATA=true)");
        String hash = encoder.encode(env.getProperty("SEED_PASSWORD", "demo1234"));
        List<ClanSeed> seeds = List.of(
                new ClanSeed("tuskers", "Tuskers", "#0F6E56", "#EF9F27", "eFootball family since 2021",
                        new String[]{"Sanju", "Arjun", "Vivek", "Nikhil", "Rahul K"}),
                new ClanSeed("lions-fc", "Lions FC", "#B45309", "#FDE68A", "Roar on every pitch",
                        new String[]{"Rahul", "Sameer", "Faiz", "Joel"}),
                new ClanSeed("eagles", "Eagles", "#1D4ED8", "#BFDBFE", "High press, higher standards",
                        new String[]{"Kiran", "Dev", "Manu", "Fahad"}),
                new ClanSeed("night-owls", "Night Owls", "#312E81", "#A5B4FC", "Late-night league grinders",
                        new String[]{"Hari", "Shyam", "Bilal", "Tony"}),
                new ClanSeed("kochi-kings", "Kochi Kings", "#993556", "#F4C0D1", "Kochi's finest",
                        new String[]{"Jomon", "Ashwin", "Ravi M"}));
        String[] platforms = {"MOBILE", "PLAYSTATION", "MOBILE", "PC", "XBOX"};
        Random rnd = new Random(7);
        List<Clan> created = new ArrayList<>();
        List<List<User>> rosters = new ArrayList<>();
        Instant t0 = Instant.now().minus(Duration.ofDays(30));
        for (ClanSeed s : seeds) {
            Clan c = new Clan();
            c.slug = s.slug();
            c.name = s.name();
            c.bio = s.bio();
            c.theme = ClanService.buildTheme(s.primary(), s.secondary());
            c.timezone = "Asia/Kolkata";
            c.createdAt = t0;
            clans.save(c);
            List<User> roster = new ArrayList<>();
            for (int i = 0; i < s.players().length; i++) {
                String display = s.players()[i];
                User u = new User();
                u.displayName = display;
                u.username = display.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "") + "_" + s.slug().substring(0, 2);
                u.usernameLower = u.username;
                u.email = u.username + "@example.test";
                u.emailLower = u.email;
                u.emailVerified = true;
                u.passwordHash = hash;
                u.platform = platforms[rnd.nextInt(platforms.length)];
                u.timezone = "Asia/Kolkata";
                u.profileCompleted = true;
                u.createdAt = t0;
                users.save(u);
                Membership m = new Membership();
                m.clanId = c.id;
                m.userId = u.id;
                m.joinedAt = t0.plus(Duration.ofHours(i));
                if (i == 0) m.roles.add("OWNER");
                if (i == 1) {
                    m.roles.add("ADMIN");
                    m.roles.add("HOST");
                }
                memberships.save(m);
                u.primaryClanId = c.id;
                users.save(u);
                roster.add(u);
            }
            c.ownerId = roster.get(0).id;
            c.memberCount = roster.size();
            clans.save(c);
            created.add(c);
            rosters.add(roster);
        }
        // Tuskers subteams
        Clan tuskers = created.get(0);
        List<User> tr = rosters.get(0);
        subteam(tuskers, "Tuskers A", tr.get(2), List.of(tr.get(1), tr.get(2)));
        subteam(tuskers, "Tuskers B", tr.get(3), List.of(tr.get(3), tr.get(4)));

        // Winter Cup: clan league, 3v3 + 1 sub, rated, round one played
        Tournament t = new Tournament();
        t.hostClanId = tuskers.id;
        t.slug = "winter-cup";
        t.name = "Tuskers Winter Cup";
        t.participantType = "CLAN";
        t.structure = "LEAGUE";
        t.entryPolicy = "OPEN";
        t.maxEntries = 8;
        t.matchFormat.starters = 3;
        t.matchFormat.subs = 1;
        t.matchFormat.games = 3;
        t.rated = true;
        t.hostIds = new ArrayList<>(List.of(tr.get(1).id));
        t.createdBy = tr.get(1).id;
        t.createdAt = t0.plus(Duration.ofDays(5));
        t.startsAt = Instant.now().minus(Duration.ofDays(8));
        t.status = "ONGOING";
        tournaments.save(t);
        List<Entry> es = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Entry e = new Entry();
            e.tournamentId = t.id;
            e.type = "CLAN";
            e.refId = created.get(i).id;
            e.clanId = created.get(i).id;
            e.displayName = created.get(i).name;
            e.roster = rosters.get(i).stream().map(u -> u.id).toList();
            e.rosterLocked = true;
            e.seed = i + 1;
            e.status = "ACCEPTED";
            e.createdAt = t.createdAt;
            entries.save(e);
            es.add(e);
        }
        FixtureService.Plan plan = fixtures.plan(t, es, t.startsAt);
        matches.saveAll(plan.matches());
        t.groupRounds = plan.groupRounds();
        t.totalRounds = plan.groupRounds();
        tournaments.save(t);
        Instant played = Instant.now().minus(Duration.ofDays(2));
        for (Match m : matches.findByTournamentIdOrderByStageAscRoundAscGroupIdAscBracketSlotAscLegAsc(t.id)) {
            if (m.round != 1) continue;
            Entry h = es.stream().filter(e -> e.id.equals(m.homeEntryId)).findFirst().orElseThrow();
            Entry w = es.stream().filter(e -> e.id.equals(m.awayEntryId)).findFirst().orElseThrow();
            List<Match.Game> games = new ArrayList<>();
            for (int g = 0; g < 3; g++) {
                games.add(new Match.Game(g + 1, h.roster.get(g), w.roster.get(g), rnd.nextInt(4), rnd.nextInt(4), false));
            }
            m.games = games;
            m.result = MatchResolver.resolve(t.matchFormat, games, false, null, null, null, m.homeEntryId, m.awayEntryId);
            m.status = "COMPLETED";
            m.recordedBy = tr.get(1).id;
            m.recordedAt = played;
            m.playedAt = played;
            // demo results are pre-approved so tables and ratings show something straight away
            m.approval = "APPROVED";
            matches.save(m);
            played = played.plusSeconds(60);
            events.publishEvent(new MatchResultRecorded(t.id, m.id, false, m.playedAt, false));
            events.publishEvent(new MatchResultFinalized(t.id, m.id, m.playedAt));
        }

        // Sunday Solo: single player knockout, registration open
        Tournament solo = new Tournament();
        solo.hostClanId = tuskers.id;
        solo.slug = "sunday-solo";
        solo.name = "Sunday Solo Knockout";
        solo.participantType = "PLAYER";
        solo.structure = "KNOCKOUT";
        solo.entryPolicy = "OPEN";
        solo.maxEntries = 16;
        solo.matchFormat.starters = 1;
        solo.matchFormat.subs = 0;
        solo.matchFormat.games = 1;
        solo.matchFormat.tieBreak = "DECIDER_GAME";
        solo.rated = true;
        solo.hostIds = new ArrayList<>(List.of(tr.get(1).id));
        solo.createdBy = tr.get(1).id;
        solo.createdAt = Instant.now();
        solo.registrationClosesAt = Instant.now().plus(Duration.ofDays(3));
        solo.startsAt = Instant.now().plus(Duration.ofDays(4));
        solo.status = "REGISTRATION";
        tournaments.save(solo);
        log.warn("Demo data ready: log in as {} (owner of Tuskers) with the seed password", tr.get(0).username);
    }

    private Subteam subteam(Clan clan, String name, User captain, List<User> members) {
        Subteam st = new Subteam();
        st.clanId = clan.id;
        st.name = name;
        st.slug = com.eclanarena.common.Slugs.slugify(name);
        st.captainIds = new ArrayList<>(List.of(captain.id));
        st.createdAt = Instant.now();
        subteams.save(st);
        for (User u : members) {
            memberships.findByClanIdAndUserId(clan.id, u.id).ifPresent(m -> {
                m.subteamId = st.id;
                memberships.save(m);
            });
        }
        return st;
    }
}
