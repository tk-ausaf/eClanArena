package com.eclanarena.tournament;

import com.eclanarena.common.Dto;
import com.eclanarena.export.ExportService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class TournamentController {
    private final TournamentService tournaments;
    private final OverviewService overview;
    private final ExportService export;

    public TournamentController(TournamentService tournaments, OverviewService overview, ExportService export) {
        this.tournaments = tournaments;
        this.overview = overview;
        this.export = export;
    }

    @GetMapping("/clans/{slug}/tournaments")
    public List<Dto.TournamentSummary> list(@PathVariable String slug, @RequestParam(required = false) String status) {
        return tournaments.listForClan(slug, status);
    }

    @GetMapping("/clans/{slug}/tournaments/{tslug}")
    public Dto.TournamentDto bySlug(@PathVariable String slug, @PathVariable String tslug) {
        return tournaments.getBySlug(slug, tslug);
    }

    @PostMapping("/clans/{slug}/tournaments")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.CreatedTournament create(@PathVariable String slug, @RequestBody TournamentService.TournamentInput in) {
        return tournaments.create(slug, in);
    }

    @GetMapping("/tournaments/{id}")
    public Dto.TournamentDto get(@PathVariable String id) {
        return tournaments.get(id);
    }

    @PatchMapping("/tournaments/{id}")
    public Dto.TournamentDto update(@PathVariable String id, @RequestBody TournamentService.TournamentInput in) {
        return tournaments.update(id, in);
    }

    @PostMapping("/tournaments/{id}/publish")
    public Dto.TournamentDto publish(@PathVariable String id, @RequestBody(required = false) TournamentService.VersionBody body) {
        return tournaments.publish(id, body);
    }

    @PostMapping("/tournaments/{id}/cancel")
    public Dto.TournamentDto cancel(@PathVariable String id, @RequestBody(required = false) TournamentService.VersionBody body) {
        return tournaments.cancel(id, body);
    }

    @GetMapping("/tournaments/{id}/overview")
    public Dto.Overview overview(@PathVariable String id) {
        return overview.overview(id);
    }

    @GetMapping("/tournaments/{id}/admin")
    public Dto.TournamentAdminView admin(@PathVariable String id) {
        return tournaments.adminView(id);
    }

    @GetMapping("/tournaments/{id}/entries")
    public List<Dto.EntryDto> entries(@PathVariable String id) {
        return tournaments.listEntries(id);
    }

    @PostMapping("/tournaments/{id}/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.EntryDto register(@PathVariable String id, @RequestBody TournamentService.EntryRequest req) {
        return tournaments.register(id, req);
    }

    @GetMapping("/tournaments/{id}/entry-options")
    public List<Dto.EntryOption> entryOptions(@PathVariable String id) {
        return tournaments.entryOptions(id);
    }

    @PostMapping("/tournaments/{id}/entries/{entryId}/decision")
    public Dto.EntryDto decide(@PathVariable String id, @PathVariable String entryId,
                               @RequestBody TournamentService.DecisionBody body) {
        return tournaments.decide(id, entryId, body);
    }

    @PutMapping("/tournaments/{id}/entries/{entryId}/roster")
    public Dto.EntryDto roster(@PathVariable String id, @PathVariable String entryId,
                               @RequestBody TournamentService.RosterBody body) {
        return tournaments.setRoster(id, entryId, body);
    }

    @PostMapping("/tournaments/{id}/entries/{entryId}/unlock-roster")
    public Dto.EntryDto unlock(@PathVariable String id, @PathVariable String entryId) {
        return tournaments.unlockRoster(id, entryId);
    }

    @DeleteMapping("/tournaments/{id}/entries/{entryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable String id, @PathVariable String entryId) {
        tournaments.withdraw(id, entryId);
    }

    @GetMapping("/tournaments/{id}/roster-warnings")
    public List<Dto.RosterWarning> warnings(@PathVariable String id) {
        return tournaments.rosterWarnings(id);
    }

    @PutMapping("/tournaments/{id}/seeds")
    public List<Dto.EntryDto> seeds(@PathVariable String id, @RequestBody TournamentService.SeedsBody body) {
        return tournaments.setSeeds(id, body);
    }

    @PostMapping("/tournaments/{id}/lock")
    public Dto.LockResult lock(@PathVariable String id, @RequestBody TournamentService.VersionBody body) {
        return tournaments.lock(id, body);
    }

    @GetMapping("/tournaments/{id}/standings")
    public List<Dto.StandingsTable> standings(@PathVariable String id) {
        return overview.standings(id);
    }

    @GetMapping("/tournaments/{id}/bracket")
    public Dto.BracketDto bracket(@PathVariable String id) {
        return overview.bracket(id);
    }

    @GetMapping("/tournaments/{id}/export")
    public Dto.ExportText export(@PathVariable String id, @RequestParam(required = false) String type,
                                 @RequestParam(required = false) Integer round) {
        return export.export(id, type, round);
    }
}
