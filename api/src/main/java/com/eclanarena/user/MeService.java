package com.eclanarena.user;

import com.eclanarena.auth.AuthService;
import com.eclanarena.auth.CurrentUser;
import com.eclanarena.auth.SessionService;
import com.eclanarena.clan.Clan;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Views;
import com.eclanarena.media.StorageService;
import com.eclanarena.membership.ClanAccess;
import com.eclanarena.membership.Membership;
import com.eclanarena.subteam.Subteam;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class MeService {
    private static final Set<String> PLATFORMS = Set.of("MOBILE", "PLAYSTATION", "XBOX", "PC");

    private final Repos.UserRepo users;
    private final Repos.MembershipRepo memberships;
    private final Repos.ClanRepo clans;
    private final Repos.SubteamRepo subteams;
    private final ClanAccess access;
    private final StorageService storage;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final AuthService auth;

    public MeService(Repos.UserRepo users, Repos.MembershipRepo memberships, Repos.ClanRepo clans,
                     Repos.SubteamRepo subteams, ClanAccess access, StorageService storage, PasswordEncoder encoder,
                     SessionService sessions, @org.springframework.context.annotation.Lazy AuthService auth) {
        this.users = users;
        this.memberships = memberships;
        this.clans = clans;
        this.subteams = subteams;
        this.access = access;
        this.storage = storage;
        this.encoder = encoder;
        this.sessions = sessions;
        this.auth = auth;
    }

    public User current() {
        String id = CurrentUser.requireId();
        return users.findById(id).filter(u -> "ACTIVE".equals(u.status)).orElseThrow(ApiException::unauthenticated);
    }

    public Dto.Me me() {
        return toMe(current());
    }

    /** Active memberships of a user, oldest first, with clan and subteam info. */
    public List<Dto.MyMembership> myMemberships(String userId) {
        List<Membership> ms = memberships.findByUserIdAndStatusOrderByJoinedAtAsc(userId, "ACTIVE");
        if (ms.isEmpty()) return List.of();
        Map<String, Clan> clanMap = new HashMap<>();
        clans.findByIdIn(ms.stream().map(m -> m.clanId).toList()).forEach(c -> clanMap.put(c.id, c));
        Set<String> teamIds = new HashSet<>();
        ms.forEach(m -> { if (m.subteamId != null) teamIds.add(m.subteamId); });
        Map<String, Subteam> teamMap = new HashMap<>();
        subteams.findByIdIn(teamIds).forEach(t -> teamMap.put(t.id, t));
        List<Dto.MyMembership> out = new ArrayList<>();
        for (Membership m : ms) {
            Clan c = clanMap.get(m.clanId);
            if (c == null || !c.active()) continue;
            Subteam t = m.subteamId == null ? null : teamMap.get(m.subteamId);
            boolean captain = access.isCaptainInClan(c, userId);
            out.add(new Dto.MyMembership(c.id, c.slug, c.name, c.logoUrl, Views.theme(c.theme),
                    access.displayRoles(c, m, captain), m.subteamId, t == null ? null : t.name, m.joinedAt));
        }
        return out;
    }

    public Dto.Me toMe(User u) {
        List<Dto.MyMembership> ms = myMemberships(u.id);
        String primary = u.primaryClanId;
        if (primary == null || ms.stream().noneMatch(m -> m.clanId().equals(u.primaryClanId))) {
            primary = ms.isEmpty() ? null : ms.get(0).clanId();
        }
        return new Dto.Me(u.id, u.username, u.displayName, u.email, u.avatarUrl, u.efootballId, u.platform, u.timezone,
                u.globalRole, u.emailVerified, u.profileCompleted, u.passwordHash != null, u.googleLinked(),
                Views.eloInfo(u.elo), u.notificationPrefs == null ? new User.NotificationPrefs() : u.notificationPrefs,
                primary, ms);
    }

    public record UpdateMe(String displayName, String username, String efootballId, String platform, String timezone,
                           Boolean profileCompleted) {}

    public Dto.Me update(UpdateMe req) {
        User u = current();
        if (req.displayName() != null) {
            String d = req.displayName().trim();
            if (d.isEmpty() || d.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED",
                    "Display name is required (up to 40 characters).", "displayName");
            u.displayName = d;
        }
        if (req.username() != null && !req.username().equals(u.username)) {
            auth.validateUsername(req.username(), u.id);
            u.username = req.username();
            u.usernameLower = req.username().toLowerCase(Locale.ROOT);
        }
        if (req.efootballId() != null) {
            String e = req.efootballId().trim();
            if (e.length() > 40) throw ApiException.unprocessable("VALIDATION_FAILED", "eFootball ID is too long.", "efootballId");
            u.efootballId = e.isEmpty() ? null : e;
        }
        if (req.platform() != null) {
            if (!PLATFORMS.contains(req.platform())) throw ApiException.unprocessable("VALIDATION_FAILED", "Unknown platform.", "platform");
            u.platform = req.platform();
        }
        if (req.timezone() != null) u.timezone = validZone(req.timezone());
        if (req.profileCompleted() != null) u.profileCompleted = req.profileCompleted();
        users.save(u);
        return toMe(u);
    }

    public static String validZone(String zone) {
        try {
            return ZoneId.of(zone).getId();
        } catch (DateTimeException e) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Unknown time zone.", "timezone");
        }
    }

    public Dto.Me uploadAvatar(MultipartFile file) {
        User u = current();
        String old = u.avatarUrl;
        u.avatarUrl = storage.storeImage(file, "avatars", u.id);
        users.save(u);
        storage.deleteImage(old);
        return toMe(u);
    }

    public record PasswordChange(String currentPassword, String newPassword) {}

    public void changePassword(PasswordChange req) {
        User u = current();
        if (u.passwordHash != null && (req.currentPassword() == null || !encoder.matches(req.currentPassword(), u.passwordHash))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BAD_CREDENTIALS", "Current password is wrong.",
                    List.of(new ApiException.FieldError("currentPassword", "BAD_CREDENTIALS", "Wrong password")));
        }
        AuthService.validatePassword(req.newPassword());
        u.passwordHash = encoder.encode(req.newPassword());
        users.save(u);
    }

    public Dto.Me setPrimaryClan(String clanId) {
        User u = current();
        if (clanId != null && memberships.findByClanIdAndUserId(clanId, u.id).filter(Membership::active).isEmpty()) {
            throw ApiException.validation("You're not a member of that clan.");
        }
        u.primaryClanId = clanId;
        users.save(u);
        return toMe(u);
    }

    public Dto.Me setPrefs(User.NotificationPrefs prefs) {
        User u = current();
        u.notificationPrefs = prefs == null ? new User.NotificationPrefs() : prefs;
        users.save(u);
        return toMe(u);
    }

    public Dto.Me disconnectGoogle() {
        User u = current();
        if (u.passwordHash == null) {
            throw ApiException.invalidState("Set a password first, or you won't be able to log in.");
        }
        u.authProviders.removeIf(p -> "GOOGLE".equals(p.type));
        users.save(u);
        return toMe(u);
    }

    /**
     * Deleting an account anonymises it: results and ratings stay in history, personal data goes.
     * Owners must transfer ownership first.
     */
    public void delete(HttpServletRequest req, HttpServletResponse res) {
        User u = current();
        if (clans.findAll().stream().anyMatch(c -> u.id.equals(c.ownerId))) {
            throw ApiException.invalidState("Transfer ownership of your clan before deleting your account.");
        }
        for (Membership m : memberships.findByUserIdAndStatusOrderByJoinedAtAsc(u.id, "ACTIVE")) {
            m.status = "LEFT";
            memberships.save(m);
            access.evict(m.clanId, u.id);
            clans.findById(m.clanId).ifPresent(c -> {
                c.memberCount = (int) memberships.countByClanIdAndStatus(c.id, "ACTIVE");
                clans.save(c);
            });
        }
        u.status = "DELETED";
        u.displayName = "Deleted player";
        u.username = "deleted_" + u.id.substring(u.id.length() - 8);
        u.usernameLower = u.username.toLowerCase(Locale.ROOT);
        u.email = null;
        u.emailLower = null;
        u.passwordHash = null;
        u.authProviders.clear();
        String oldAvatar = u.avatarUrl;
        u.avatarUrl = null;
        u.efootballId = null;
        users.save(u);
        storage.deleteImage(oldAvatar);
        sessions.revokeAll(u.id);
        sessions.end(req, res);
    }
}
