package com.eclanarena.results;

import com.eclanarena.common.Dto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/matches")
public class MatchController {
    private final ResultService results;

    public MatchController(ResultService results) {
        this.results = results;
    }

    @GetMapping("/{id}")
    public Dto.MatchDto get(@PathVariable String id) {
        return results.get(id);
    }

    @PutMapping("/{id}/lineup")
    public Dto.LineupResponse lineup(@PathVariable String id, @RequestBody ResultService.LineupRequest req) {
        return results.submitLineup(id, req);
    }

    @PutMapping("/{id}/result")
    public Dto.ResultResponse result(@PathVariable String id, @RequestBody ResultService.ResultRequest req) {
        return results.record(id, req);
    }

    @PostMapping("/{id}/walkover")
    public Dto.ResultResponse walkover(@PathVariable String id, @RequestBody ResultService.WalkoverRequest req) {
        return results.walkover(id, req);
    }

    @PostMapping("/{id}/dispute")
    public Dto.MatchDto dispute(@PathVariable String id, @RequestBody ResultService.DisputeRequest req) {
        return results.dispute(id, req);
    }

    /** Super admin only; the body ({ version }) is optional. */
    @PostMapping("/{id}/approve")
    public Dto.MatchDto approve(@PathVariable String id,
                                @RequestBody(required = false) ResultService.ApproveRequest req) {
        return results.approve(id, req);
    }

    /** Host keeps a disputed result: { version, note }. To correct it, the host edits the result instead. */
    @PostMapping("/{id}/settle")
    public Dto.MatchDto settle(@PathVariable String id, @RequestBody ResultService.SettleRequest req) {
        return results.settle(id, req);
    }

    /** Host or super admin: { version, reason, advance? } (advance HOME|AWAY required for knockout ties). */
    @PostMapping("/{id}/void")
    public Dto.MatchDto voidMatch(@PathVariable String id, @RequestBody ResultService.VoidRequest req) {
        return results.voidMatch(id, req);
    }

    /** Either side's captains/admins or the host: { version, scheduledAt|null }. */
    @PutMapping("/{id}/schedule")
    public Dto.MatchDto schedule(@PathVariable String id, @RequestBody ResultService.ScheduleRequest req) {
        return results.schedule(id, req);
    }
}
