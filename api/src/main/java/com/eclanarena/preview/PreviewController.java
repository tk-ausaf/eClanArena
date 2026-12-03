package com.eclanarena.preview;

import com.eclanarena.clan.Clan;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.config.AppProperties;
import com.eclanarena.tournament.Tournament;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * Open Graph HTML for chat-app crawlers. nginx rewrites bot requests for /{clan} and
 * /{clan}/tournaments/{t} to /preview/..., so shared links show the clan's name, logo and member count.
 */
@RestController
public class PreviewController {
    private static final Map<String, String> STATUS = Map.of(
            "DRAFT", "Draft", "REGISTRATION", "Registration open", "LOCKED", "Locked",
            "ONGOING", "Ongoing", "COMPLETED", "Completed", "CANCELLED", "Cancelled");

    private final Repos.ClanRepo clans;
    private final Repos.TournamentRepo tournaments;
    private final AppProperties props;

    public PreviewController(Repos.ClanRepo clans, Repos.TournamentRepo tournaments, AppProperties props) {
        this.clans = clans;
        this.tournaments = tournaments;
        this.props = props;
    }

    @GetMapping(value = "/preview/**", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> preview(HttpServletRequest req) {
        String path = req.getRequestURI().substring("/preview".length());
        String[] parts = path.replaceAll("^/+|/+$", "").split("/");
        String title = props.brandName();
        String description = "eFootball clans, tournaments and rankings.";
        String image = null;
        String url = props.baseUrl() + path;

        Optional<Clan> clan = parts.length > 0 && !parts[0].isEmpty() && !Slugs.isReserved(parts[0])
                ? clans.findBySlug(parts[0]).filter(Clan::active) : Optional.empty();
        if (clan.isPresent()) {
            Clan c = clan.get();
            title = c.name + " | " + props.brandName();
            description = c.memberCount + " members, clan Elo " + c.elo.rounded() + (c.bio == null ? "" : ". " + c.bio);
            image = c.logoUrl;
            if (parts.length >= 3 && "tournaments".equals(parts[1])) {
                Optional<Tournament> t = tournaments.findByHostClanIdAndSlug(c.id, parts[2]).filter(x -> !"DRAFT".equals(x.status));
                if (t.isPresent()) {
                    Tournament x = t.get();
                    title = x.name + " | " + c.name;
                    description = "Hosted by " + c.name + ". " + label(x) + ". " + STATUS.getOrDefault(x.status, x.status) + ".";
                }
            }
        }
        String img = image == null ? "" : "<meta property=\"og:image\" content=\"" + esc(abs(image)) + "\">\n";
        String html = """
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8">
                <title>%s</title>
                <meta property="og:type" content="website">
                <meta property="og:site_name" content="%s">
                <meta property="og:title" content="%s">
                <meta property="og:description" content="%s">
                <meta property="og:url" content="%s">
                %s<meta name="twitter:card" content="summary">
                </head><body><a href="%s">%s</a></body></html>
                """.formatted(esc(title), esc(props.brandName()), esc(title), esc(description), esc(url), img, esc(url), esc(title));
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5))).contentType(MediaType.TEXT_HTML).body(html);
    }

    private String abs(String path) {
        return path.startsWith("http") ? path : props.baseUrl() + path;
    }

    private static String label(Tournament t) {
        String type = switch (t.participantType) {
            case "PLAYER" -> "Single player";
            case "CLAN" -> "Clan vs clan";
            default -> "Subteam vs subteam";
        };
        String structure = switch (t.structure) {
            case "LEAGUE" -> "league";
            case "KNOCKOUT" -> "knockout";
            default -> "groups then knockout";
        };
        return type + ", " + structure;
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s);
    }
}
