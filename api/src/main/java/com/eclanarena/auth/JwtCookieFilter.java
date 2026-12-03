package com.eclanarena.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Reads the access token from the httpOnly cookie (browsers) or an Authorization: Bearer header (scripts).
 * An invalid or expired token leaves the request anonymous, so public pages keep working; protected
 * endpoints then answer 401 TOKEN_EXPIRED and the client refreshes.
 */
public class JwtCookieFilter extends OncePerRequestFilter {
    public static final String EXPIRED_ATTR = "eclanarena.tokenExpired";
    public static final String BEARER_ATTR = "eclanarena.bearer";

    private final JwtService jwt;

    public JwtCookieFilter(JwtService jwt) {
        this.jwt = jwt;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        Optional<String> token = AuthCookies.read(req, AuthCookies.ACCESS);
        String header = req.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            token = Optional.of(header.substring(7).trim());
            req.setAttribute(BEARER_ATTR, Boolean.TRUE);
        }
        token.ifPresent(t -> jwt.parse(t).ifPresentOrElse(p -> {
            var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + p.role()));
            var auth = new UsernamePasswordAuthenticationToken(p, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(auth);
        }, () -> req.setAttribute(EXPIRED_ATTR, Boolean.TRUE)));
        chain.doFilter(req, res);
    }
}
