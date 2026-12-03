package com.eclanarena.common;

import com.eclanarena.auth.CurrentUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * POSTs carrying an Idempotency-Key header are answered once; repeats with the same key (per caller and
 * path) replay the first successful response. Records expire after 24 hours (TTL index).
 */
@Component
public class IdempotencyFilter extends OncePerRequestFilter {
    private static final String COLLECTION = "idempotencyKeys";
    private final MongoTemplate mongo;

    public IdempotencyFilter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        String key = req.getHeader("Idempotency-Key");
        return !"POST".equals(req.getMethod()) || key == null || key.isBlank() || key.length() > 128
                || !req.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String id = CurrentUser.id().orElse("anon:" + req.getRemoteAddr()) + "|" + req.getRequestURI() + "|"
                + req.getHeader("Idempotency-Key");
        Document existing = mongo.getCollection(COLLECTION).find(new Document("_id", id)).first();
        if (existing != null) {
            res.setStatus(existing.getInteger("status"));
            res.setContentType(existing.getString("contentType"));
            res.setHeader("Idempotent-Replay", "true");
            byte[] body = existing.getString("body").getBytes(StandardCharsets.UTF_8);
            res.getOutputStream().write(body);
            return;
        }
        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(res);
        try {
            chain.doFilter(req, wrapper);
            int status = wrapper.getStatus();
            if (status >= 200 && status < 300) {
                String body = new String(wrapper.getContentAsByteArray(), StandardCharsets.UTF_8);
                Document doc = new Document("_id", id).append("status", status)
                        .append("contentType", wrapper.getContentType() == null ? "application/json" : wrapper.getContentType())
                        .append("body", body).append("createdAt", new Date());
                try {
                    mongo.getCollection(COLLECTION).insertOne(doc);
                } catch (RuntimeException ignored) {
                    // a concurrent duplicate already stored the first response
                }
            }
        } finally {
            wrapper.copyBodyToResponse();
        }
    }
}
