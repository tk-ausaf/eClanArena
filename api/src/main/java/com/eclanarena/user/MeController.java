package com.eclanarena.user;

import com.eclanarena.common.Dto;
import com.eclanarena.notification.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {
    private final MeService me;
    private final DashboardService dashboard;
    private final NotificationService notifications;

    public MeController(MeService me, DashboardService dashboard, NotificationService notifications) {
        this.me = me;
        this.dashboard = dashboard;
        this.notifications = notifications;
    }

    @GetMapping
    public Dto.Me get() {
        return me.me();
    }

    @PatchMapping
    public Dto.Me update(@RequestBody MeService.UpdateMe req) {
        return me.update(req);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(HttpServletRequest req, HttpServletResponse res) {
        me.delete(req, res);
    }

    @PostMapping("/avatar")
    public Dto.Me avatar(@RequestPart("file") MultipartFile file) {
        return me.uploadAvatar(file);
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@RequestBody MeService.PasswordChange req) {
        me.changePassword(req);
    }

    public record PrimaryClan(String clanId) {}

    @PutMapping("/primary-clan")
    public Dto.Me primaryClan(@RequestBody PrimaryClan req) {
        return me.setPrimaryClan(req.clanId());
    }

    @PutMapping("/notification-preferences")
    public Dto.Me prefs(@RequestBody User.NotificationPrefs prefs) {
        return me.setPrefs(prefs);
    }

    @GetMapping("/dashboard")
    public Dto.Dashboard dashboard() {
        return dashboard.dashboard();
    }

    @GetMapping("/notifications")
    public Dto.NotificationPage notifications(@RequestParam(required = false) Boolean unread,
                                              @RequestParam(required = false) Integer page,
                                              @RequestParam(required = false) Integer size) {
        return notifications.feed(Boolean.TRUE.equals(unread), page, size);
    }

    @GetMapping("/notifications/unread-count")
    public Map<String, Long> unread() {
        return Map.of("unread", notifications.unreadCount());
    }

    @PostMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        notifications.markAllRead();
    }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable String id) {
        notifications.markRead(id);
    }
}
