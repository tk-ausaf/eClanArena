package com.eclanarena.auth;

import com.eclanarena.common.ApiException;
import com.eclanarena.common.RateLimiter;
import com.eclanarena.common.Repos;
import com.eclanarena.common.Slugs;
import com.eclanarena.config.AppProperties;
import com.eclanarena.notification.NotificationService;
import com.eclanarena.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class AuthService {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int LOGIN_LIMIT = 5;

    private final Repos.UserRepo users;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final EmailTokenService tokens;
    private final NotificationService notifications;
    private final RateLimiter limiter;
    private final AppProperties props;

    public AuthService(Repos.UserRepo users, PasswordEncoder encoder, SessionService sessions, EmailTokenService tokens,
                       NotificationService notifications, RateLimiter limiter, AppProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
        this.tokens = tokens;
        this.notifications = notifications;
        this.limiter = limiter;
        this.props = props;
    }

    public record SignupRequest(String displayName, String username, String email, String password) {}

    public record LoginRequest(String login, String password, boolean rememberMe) {}

    public record Availability(String username, boolean available, String reason) {}

    public Availability usernameAvailable(String u) {
        if (u == null || !Slugs.USERNAME.matcher(u).matches()) return new Availability(u, false, "INVALID");
        if (Slugs.isReserved(u.toLowerCase(Locale.ROOT))) return new Availability(u, false, "RESERVED");
        // Only the bootstrap may create the super admin's account, so nobody can claim that name first.
        if (props.isSuperAdminUsername(u)) return new Availability(u, false, "RESERVED");
        boolean taken = users.findByUsernameLower(u.toLowerCase(Locale.ROOT)).isPresent();
        return new Availability(u, !taken, taken ? "TAKEN" : null);
    }

    public static void validatePassword(String password) {
        if (password == null || password.length() < 8 || !password.matches(".*\\d.*") || password.length() > 128) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED",
                    "Passwords need 8+ characters and at least one number.",
                    List.of(new ApiException.FieldError("password", "VALIDATION_FAILED", "8+ characters, 1 number")));
        }
    }

    public void validateUsername(String username, String selfId) {
        Availability a = usernameAvailable(username);
        if (a.available()) return;
        if ("TAKEN".equals(a.reason()) && selfId != null
                && users.findByUsernameLower(username.toLowerCase(Locale.ROOT)).map(x -> x.id.equals(selfId)).orElse(false)) {
            return;
        }
        String msg = switch (a.reason()) {
            case "TAKEN" -> "That username's taken. Try another.";
            case "RESERVED" -> "That username is reserved. Try another.";
            default -> "Usernames are 3-24 letters, numbers or underscores.";
        };
        throw new ApiException("TAKEN".equals(a.reason()) ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_ENTITY,
                "TAKEN".equals(a.reason()) ? "USERNAME_TAKEN" : "VALIDATION_FAILED", msg,
                List.of(new ApiException.FieldError("username", "USERNAME_TAKEN", msg)));
    }

    public User signup(SignupRequest req, HttpServletRequest http, HttpServletResponse res) {
        limiter.require("signup:ip:" + http.getRemoteAddr(), LOGIN_LIMIT, LOGIN_WINDOW);
        String displayName = req.displayName() == null ? "" : req.displayName().trim();
        if (displayName.isEmpty() || displayName.length() > 40) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Display name is required (up to 40 characters).", "displayName");
        }
        validateUsername(req.username(), null);
        String email = req.email() == null ? "" : req.email().trim();
        if (!EMAIL.matcher(email).matches() || email.length() > 254) {
            throw ApiException.unprocessable("VALIDATION_FAILED", "Enter a valid email address.", "email");
        }
        if (users.findByEmailLower(email.toLowerCase(Locale.ROOT)).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "An account already uses that email. Log in instead.",
                    List.of(new ApiException.FieldError("email", "EMAIL_TAKEN", "Already registered")));
        }
        validatePassword(req.password());

        User u = new User();
        u.username = req.username();
        u.usernameLower = req.username().toLowerCase(Locale.ROOT);
        u.displayName = displayName;
        u.email = email;
        u.emailLower = email.toLowerCase(Locale.ROOT);
        u.passwordHash = encoder.encode(req.password());
        u.profileCompleted = false;
        u.createdAt = Instant.now();
        users.save(u);
        sendVerification(u);
        sessions.start(u, true, res);
        return u;
    }

    public void sendVerification(User u) {
        if (u.email == null || u.emailVerified) return;
        String token = tokens.create(u.id, "VERIFY", Duration.ofDays(3));
        notifications.sendEmail(u.email, "Confirm your email",
                "Hi " + u.displayName + ",\n\nConfirm your email to join clans and enter tournaments:\n"
                        + props.baseUrl() + "/api/v1/auth/verify-email?token=" + token + "\n");
    }

    public void verifyEmail(String token) {
        String uid = tokens.consume(token, "VERIFY");
        users.findById(uid).ifPresent(u -> {
            u.emailVerified = true;
            users.save(u);
        });
    }

    public User login(LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        String login = req.login() == null ? "" : req.login().trim().toLowerCase(Locale.ROOT);
        String ipKey = "loginfail:ip:" + http.getRemoteAddr();
        String acctKey = "loginfail:acct:" + login;
        if (limiter.isBlocked(ipKey, LOGIN_LIMIT, LOGIN_WINDOW) || limiter.isBlocked(acctKey, LOGIN_LIMIT, LOGIN_WINDOW)) {
            throw RateLimiter.tooMany();
        }
        Optional<User> found = login.contains("@") ? users.findByEmailLower(login) : users.findByUsernameLower(login);
        User u = found.filter(x -> "ACTIVE".equals(x.status)).orElse(null);
        if (u == null || u.passwordHash == null || req.password() == null || !encoder.matches(req.password(), u.passwordHash)) {
            limiter.record(ipKey);
            limiter.record(acctKey);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "That login and password don't match.");
        }
        limiter.reset(acctKey);
        sessions.start(u, req.rememberMe(), res);
        return u;
    }

    public void requestPasswordReset(String email, HttpServletRequest http) {
        limiter.require("reset:ip:" + http.getRemoteAddr(), LOGIN_LIMIT, LOGIN_WINDOW);
        if (email == null) return;
        users.findByEmailLower(email.trim().toLowerCase(Locale.ROOT)).filter(u -> "ACTIVE".equals(u.status)).ifPresent(u -> {
            String token = tokens.create(u.id, "RESET", Duration.ofHours(1));
            notifications.sendEmail(u.email, "Reset your password",
                    "Hi " + u.displayName + ",\n\nReset your password with this link (valid for 1 hour):\n"
                            + props.baseUrl() + "/reset-password?token=" + token
                            + "\n\nIf you didn't ask for this, ignore this email.\n");
        });
    }

    public void confirmPasswordReset(String token, String password) {
        validatePassword(password);
        String uid = tokens.consume(token, "RESET");
        User u = users.findById(uid).orElseThrow(() -> ApiException.notFound("User"));
        u.passwordHash = encoder.encode(password);
        u.emailVerified = true; // they proved control of the inbox
        users.save(u);
        sessions.revokeAll(u.id);
    }
}
