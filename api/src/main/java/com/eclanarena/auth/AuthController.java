package com.eclanarena.auth;

import com.eclanarena.common.Repos;
import com.eclanarena.config.AppProperties;
import com.eclanarena.user.MeService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final SessionService sessions;
    private final MeService me;
    private final Repos.UserRepo users;
    private final AppProperties props;
    private final ObjectProvider<ClientRegistrationRepository> google;

    public AuthController(AuthService auth, SessionService sessions, MeService me, Repos.UserRepo users,
                          AppProperties props, ObjectProvider<ClientRegistrationRepository> google) {
        this.auth = auth;
        this.sessions = sessions;
        this.me = me;
        this.users = users;
        this.props = props;
        this.google = google;
    }

    /** Touching the token makes Spring write the XSRF-TOKEN cookie. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("googleEnabled", google.getIfAvailable() != null, "brandName", props.brandName(),
                "publicUrl", props.baseUrl());
    }

    @GetMapping("/username-available")
    public AuthService.Availability usernameAvailable(@RequestParam("u") String u) {
        return auth.usernameAvailable(u);
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public Object signup(@RequestBody AuthService.SignupRequest req, HttpServletRequest http, HttpServletResponse res) {
        var u = auth.signup(req, http, res);
        return me.toMe(u);
    }

    @PostMapping("/login")
    public Object login(@RequestBody AuthService.LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        var u = auth.login(req, http, res);
        return me.toMe(u);
    }

    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest req, HttpServletResponse res) {
        sessions.refresh(req, res, id -> users.findById(id).orElse(null));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest req, HttpServletResponse res) {
        sessions.end(req, res);
        return ResponseEntity.noContent().build();
    }

    public record ResetRequest(String email) {}

    public record ResetConfirm(String token, String password) {}

    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void passwordReset(@RequestBody ResetRequest req, HttpServletRequest http) {
        auth.requestPasswordReset(req.email(), http);
    }

    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void passwordResetConfirm(@RequestBody ResetConfirm req) {
        auth.confirmPasswordReset(req.token(), req.password());
    }

    /** Link from the verification email; lands the player back in the app. */
    @GetMapping("/verify-email")
    public void verifyEmail(@RequestParam String token, HttpServletResponse res) throws IOException {
        try {
            auth.verifyEmail(token);
            res.sendRedirect(props.baseUrl() + "/settings?verified=1");
        } catch (RuntimeException e) {
            res.sendRedirect(props.baseUrl() + "/settings?verified=0");
        }
    }

    @PostMapping("/verify-email/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification() {
        users.findById(CurrentUser.requireId()).ifPresent(auth::sendVerification);
    }

    /** Starts Google login. ?next= survives the round trip (deep links). */
    @GetMapping("/oauth2/google")
    public void googleStart(@RequestParam(required = false) String next, HttpServletRequest req, HttpServletResponse res)
            throws IOException {
        if (google.getIfAvailable() == null) {
            res.sendRedirect(props.baseUrl() + "/login?error=google-disabled");
            return;
        }
        req.getSession(true).setAttribute(GoogleLoginSuccessHandler.NEXT_ATTR, GoogleLoginSuccessHandler.safeNext(next));
        CurrentUser.id().ifPresent(uid -> req.getSession().setAttribute(GoogleLoginSuccessHandler.LINK_ATTR, uid));
        res.sendRedirect("/api/v1/auth/oauth2/authorization/google");
    }

    @PostMapping("/google/disconnect")
    public Object disconnectGoogle() {
        return me.disconnectGoogle();
    }
}
