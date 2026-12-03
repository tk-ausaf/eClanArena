package com.eclanarena.user;

import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import com.eclanarena.leaderboard.LeaderboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class PlayerController {
    private final PlayerService players;
    private final LeaderboardService leaderboards;

    public PlayerController(PlayerService players, LeaderboardService leaderboards) {
        this.players = players;
        this.leaderboards = leaderboards;
    }

    @GetMapping("/players/search")
    public List<Dto.UserLite> search(@RequestParam(required = false) String q) {
        return players.search(q);
    }

    @GetMapping("/players/{username}")
    public Dto.PlayerProfile profile(@PathVariable String username) {
        return players.profile(username);
    }

    @GetMapping("/players/{username}/games")
    public PageResponse<Dto.PlayerGame> games(@PathVariable String username, @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size) {
        return players.games(username, page, size);
    }

    @GetMapping("/players/{username}/rating-history")
    public List<Dto.RatingPoint> history(@PathVariable String username) {
        return players.ratingHistory(username);
    }

    @GetMapping("/leaderboards/players")
    public Dto.PlayerLeaderboard playerBoard(@RequestParam(required = false) String platform,
                                             @RequestParam(required = false) String clan,
                                             @RequestParam(required = false) Integer page,
                                             @RequestParam(required = false) Integer size) {
        return leaderboards.players(platform, clan, page, size);
    }

    @GetMapping("/leaderboards/clans")
    public PageResponse<Dto.ClanLeaderboardRow> clanBoard(@RequestParam(required = false) Integer page,
                                                          @RequestParam(required = false) Integer size) {
        return leaderboards.clans(page, size);
    }

    @GetMapping("/health")
    public java.util.Map<String, String> health() {
        return java.util.Map.of("status", "UP");
    }
}
