package com.eclanarena.auth;

import com.eclanarena.config.AppProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

@Component
public class AuthCookies {
    public static final String ACCESS = "access_token";
    public static final String REFRESH = "refresh_token";
    /** Refresh cookie is only sent to the auth endpoints. */
    private static final String REFRESH_PATH = "/api/v1/auth";

    private final boolean secure;

    public AuthCookies(AppProperties props) {
        this.secure = props.cookiesSecure();
    }

    public void setAccess(HttpServletResponse res, String token, Duration ttl) {
        add(res, ResponseCookie.from(ACCESS, token).httpOnly(true).secure(secure).sameSite("Lax")
                .path("/").maxAge(ttl).build());
    }

    /** remember=false makes a session cookie that dies with the browser. */
    public void setRefresh(HttpServletResponse res, String token, Duration ttl, boolean remember) {
        ResponseCookie.ResponseCookieBuilder b = ResponseCookie.from(REFRESH, token).httpOnly(true).secure(secure)
                .sameSite("Lax").path(REFRESH_PATH);
        if (remember) b.maxAge(ttl);
        add(res, b.build());
    }

    public void clear(HttpServletResponse res) {
        add(res, ResponseCookie.from(ACCESS, "").httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(0).build());
        add(res, ResponseCookie.from(REFRESH, "").httpOnly(true).secure(secure).sameSite("Lax").path(REFRESH_PATH).maxAge(0).build());
    }

    public static Optional<String> read(HttpServletRequest req, String name) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) return Optional.empty();
        for (Cookie c : cookies) {
            if (name.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) return Optional.of(c.getValue());
        }
        return Optional.empty();
    }

    private static void add(HttpServletResponse res, ResponseCookie cookie) {
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
