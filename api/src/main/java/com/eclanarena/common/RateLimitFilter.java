package com.eclanarena.common;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/** General API limit: 120 requests per minute per user (or per IP when anonymous). */
@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private final RateLimiter limiter;
    private final ObjectMapper json;
    private final AppProperties props;

    public RateLimitFilter(RateLimiter limiter, ObjectMapper json, AppProperties props) {
        this.limiter = limiter;
        this.json = json;
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String key = "api:" + CurrentUser.id().orElse("ip:" + req.getRemoteAddr());
        if (!limiter.tryAcquire(key, 120, Duration.ofMinutes(1))) {
            res.setStatus(429);
            res.setHeader("Retry-After", "60");
            res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            json.writeValue(res.getOutputStream(), GlobalExceptionHandler.problemBody(props.baseUrl(),
                    HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests. Slow down a little.", List.of()));
            return;
        }
        chain.doFilter(req, res);
    }
}
