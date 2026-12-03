package com.eclanarena.admin;

import com.eclanarena.clan.ClanService;
import com.eclanarena.common.Dto;
import com.eclanarena.common.PageResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;

/** Super admin API. POST /admin/clans is the same endpoint scripts can call with a Bearer token. */
@RestController
@RequestMapping("/api/v1")
public class AdminController {
    private final AdminService admin;
    private final ClanService clans;

    public AdminController(AdminService admin, ClanService clans) {
        this.admin = admin;
        this.clans = clans;
    }

    @GetMapping("/admin/clans")
    public PageResponse<Dto.AdminClan> list(@RequestParam(required = false) String q, @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer size) {
        return admin.list(q, page, size);
    }

    @GetMapping("/admin/clans/slug-available")
    public Dto.SlugAvailability slug(@RequestParam String slug) {
        return admin.slugAvailable(slug);
    }

    @PostMapping("/admin/clans")
    @ResponseStatus(HttpStatus.CREATED)
    public Dto.RegisterClanResponse register(@RequestBody AdminService.RegisterClan req) {
        return admin.register(req);
    }

    @PatchMapping("/admin/clans/{id}")
    public Dto.AdminClan patch(@PathVariable String id, @RequestBody AdminService.PatchClan req) {
        return admin.patch(id, req);
    }

    @PatchMapping("/admin/clans/{id}/status")
    public Dto.AdminClan status(@PathVariable String id, @RequestBody AdminService.StatusBody body) {
        return admin.setStatus(id, body);
    }

    @PostMapping("/admin/clans/{id}/transfer-owner")
    public Dto.AdminClan transfer(@PathVariable String id, @RequestBody AdminService.TransferBody body) {
        return admin.transferOwner(id, body);
    }

    @PostMapping("/admin/clans/{id}/logo")
    public Dto.AdminClan logo(@PathVariable String id, @RequestPart("file") MultipartFile file) {
        return admin.uploadLogo(id, file);
    }

    @GetMapping("/admin/results")
    public PageResponse<Dto.AdminResultRow> results(@RequestParam(required = false) String approval,
                                                    @RequestParam(required = false) Integer page,
                                                    @RequestParam(required = false) Integer size) {
        return admin.results(approval, page, size);
    }

    @GetMapping("/admin/audit")
    public PageResponse<Dto.AuditEntry> audit(@RequestParam(required = false) String action,
                                              @RequestParam(required = false) String clanId,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size) {
        return admin.audit(action, clanId, from, to, page, size);
    }

    /** Starts a full Elo recompute in the background (202). */
    @PostMapping("/admin/ratings/recompute")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void recompute() {
        admin.recomputeRatings();
    }

    @GetMapping("/invites/{token}")
    public Dto.OwnerInviteInfo invite(@PathVariable String token) {
        return admin.inviteInfo(token);
    }

    @PostMapping("/invites/{token}/claim")
    public Dto.ClanDetail claim(@PathVariable String token) {
        return clans.detail(admin.claimInvite(token));
    }
}
