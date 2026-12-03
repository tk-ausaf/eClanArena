package com.eclanarena.auth;

import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.config.AppProperties;
import com.eclanarena.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Google sign-in. Accounts are matched by the verified Google subject. A logged-in player who starts the
 * flow links Google to their account; a new subject whose verified email matches a verified account is
 * linked to it; otherwise a new player is created and sent to /welcome.
 */
@Component
public class GoogleLoginSuccessHandler implements AuthenticationSuccessHandler {
    public static final String NEXT_ATTR = "eclanarena.oauthNext";
    public static final String LINK_ATTR = "eclanarena.oauthLinkUser";

    private final Repos.UserRepo users;
    private final SessionService sessions;
    private final AppProperties props;

    public GoogleLoginSuccessHandler(Repos.UserRepo users, SessionService sessions, AppProperties props) {
        this.users = users;
        this.sessions = sessions;
        this.props = props;
    }

    /** Only same-site relative paths are allowed as redirect targets. */
    public static String safeNext(String next) {
        if (next == null || !next.startsWith("/") || next.startsWith("//") || next.contains("\\")) return "/";
        return next;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest req, HttpServletResponse res, Authentication authentication)
            throws IOException {
        OAuth2User g = (OAuth2User) authentication.getPrincipal();
        String subject = g.getName();
        String email = g.getAttribute("email");
        Boolean verified = g.getAttribute("email_verified");
        String name = g.getAttribute("name");
        String picture = g.getAttribute("picture");

        HttpSession session = req.getSession(false);
        String next = session == null ? "/" : (String) Optional.ofNullable(session.getAttribute(NEXT_ATTR)).orElse("/");
        String linkUserId = session == null ? null : (String) session.getAttribute(LINK_ATTR);

        User user = users.findByAuthProvidersTypeAndAuthProvidersSubject("GOOGLE", subject).orElse(null);
        if (user == null && linkUserId != null) {
            user = users.findById(linkUserId).orElse(null);
            if (user != null) addGoogle(user, subject);
        }
        if (user == null && Boolean.TRUE.equals(verified) && email != null) {
            user = users.findByEmailLower(email.toLowerCase(Locale.ROOT)).filter(u -> u.emailVerified).orElse(null);
            if (user != null) addGoogle(user, subject);
        }
        boolean created = false;
        if (user == null) {
            user = new User();
            user.authProviders.add(new User.AuthProvider("GOOGLE", subject));
            user.displayName = name == null || name.isBlank() ? "Player" : name.trim();
            if (user.displayName.length() > 40) user.displayName = user.displayName.substring(0, 40);
            user.username = uniqueUsername(email != null ? email.substring(0, email.indexOf('@')) : user.displayName);
            user.usernameLower = user.username.toLowerCase(Locale.ROOT);
            if (email != null && users.findByEmailLower(email.toLowerCase(Locale.ROOT)).isEmpty()) {
                user.email = email;
                user.emailLower = email.toLowerCase(Locale.ROOT);
                user.emailVerified = Boolean.TRUE.equals(verified);
            }
            user.avatarUrl = picture;
            user.createdAt = Instant.now();
            users.save(user);
            created = true;
        }
        if (!"ACTIVE".equals(user.status)) {
            res.sendRedirect(props.baseUrl() + "/login?error=account");
            return;
        }
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        sessions.start(user, true, res);
        String target = (created || !user.profileCompleted) ? "/welcome?next=" + java.net.URLEncoder.encode(next,
                java.nio.charset.StandardCharsets.UTF_8) : next;
        res.sendRedirect(props.baseUrl() + target);
    }

    private void addGoogle(User user, String subject) {
        if (!user.googleLinked()) {
            user.authProviders.add(new User.AuthProvider("GOOGLE", subject));
            users.save(user);
        }
    }

    private String uniqueUsername(String base) {
        String b = base.replaceAll("[^A-Za-z0-9_]", "");
        if (b.length() < 3) b = "player" + b;
        if (b.length() > 18) b = b.substring(0, 18);
        String candidate = b;
        int n = 1;
        while (users.findByUsernameLower(candidate.toLowerCase(Locale.ROOT)).isPresent() || Slugs.isReserved(candidate.toLowerCase(Locale.ROOT))
                || props.isSuperAdminUsername(candidate)) {
            candidate = b + (++n);
        }
        return candidate;
    }
}
