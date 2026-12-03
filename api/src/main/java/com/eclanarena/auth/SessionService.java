package com.eclanarena.auth;

import com.eclanarena.common.ApiException;
import com.eclanarena.config.AppProperties;
import com.eclanarena.user.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/** Access token + rotating, hashed, revocable refresh token. */
@Service
public class SessionService {
    private final JwtService jwt;
    private final AuthCookies cookies;
    private final MongoTemplate mongo;
    private final Duration refreshTtl;

    public SessionService(JwtService jwt, AuthCookies cookies, MongoTemplate mongo, AppProperties props) {
        this.jwt = jwt;
        this.cookies = cookies;
        this.mongo = mongo;
        this.refreshTtl = Duration.ofDays(props.jwt().refreshTtlDays());
    }

    public void start(User user, boolean remember, HttpServletResponse res) {
        String raw = TokenHashes.newToken();
        RefreshToken rt = new RefreshToken();
        rt.userId = user.id;
        rt.hash = TokenHashes.sha256(raw);
        rt.remember = remember;
        rt.createdAt = Instant.now();
        rt.expiresAt = rt.createdAt.plus(remember ? refreshTtl : Duration.ofDays(1));
        mongo.save(rt);
        cookies.setAccess(res, jwt.issue(user.id, user.globalRole), jwt.accessTtl());
        cookies.setRefresh(res, raw, refreshTtl, remember);
    }

    /** Rotates the refresh token. Reuse of a revoked token revokes every session of that user. */
    public String refresh(HttpServletRequest req, HttpServletResponse res, java.util.function.Function<String, User> loadUser) {
        String raw = AuthCookies.read(req, AuthCookies.REFRESH).orElse(null);
        if (raw == null) {
            cookies.clear(res);
            throw ApiException.unauthenticated();
        }
        RefreshToken rt = mongo.findOne(Query.query(Criteria.where("hash").is(TokenHashes.sha256(raw))), RefreshToken.class);
        if (rt == null || rt.expiresAt.isBefore(Instant.now())) {
            cookies.clear(res);
            throw ApiException.unauthenticated();
        }
        if (rt.revoked) {
            revokeAll(rt.userId);
            cookies.clear(res);
            throw ApiException.unauthenticated();
        }
        User user = loadUser.apply(rt.userId);
        if (user == null || !"ACTIVE".equals(user.status)) {
            cookies.clear(res);
            throw ApiException.unauthenticated();
        }
        mongo.updateFirst(Query.query(Criteria.where("_id").is(rt.id)), Update.update("revoked", true), RefreshToken.class);
        start(user, rt.remember, res);
        return user.id;
    }

    public void end(HttpServletRequest req, HttpServletResponse res) {
        AuthCookies.read(req, AuthCookies.REFRESH).ifPresent(raw -> mongo.updateFirst(
                Query.query(Criteria.where("hash").is(TokenHashes.sha256(raw))), Update.update("revoked", true),
                RefreshToken.class));
        cookies.clear(res);
    }

    public void revokeAll(String userId) {
        mongo.updateMulti(Query.query(Criteria.where("userId").is(userId)), Update.update("revoked", true), RefreshToken.class);
    }
}
