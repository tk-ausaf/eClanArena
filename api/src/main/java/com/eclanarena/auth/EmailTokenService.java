package com.eclanarena.auth;

import com.eclanarena.common.ApiException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
public class EmailTokenService {
    private final MongoTemplate mongo;

    public EmailTokenService(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public String create(String userId, String purpose, Duration ttl) {
        String raw = TokenHashes.newToken();
        EmailToken t = new EmailToken();
        t.userId = userId;
        t.purpose = purpose;
        t.hash = TokenHashes.sha256(raw);
        t.expiresAt = Instant.now().plus(ttl);
        mongo.save(t);
        return raw;
    }

    /** Marks the token used and returns its user id. */
    public String consume(String raw, String purpose) {
        if (raw == null || raw.isBlank()) throw ApiException.validation("This link is invalid or has expired.");
        EmailToken t = mongo.findAndModify(
                Query.query(Criteria.where("hash").is(TokenHashes.sha256(raw)).and("purpose").is(purpose)
                        .and("used").is(false).and("expiresAt").gt(Instant.now())),
                Update.update("used", true), EmailToken.class);
        if (t == null) throw ApiException.validation("This link is invalid or has expired.");
        return t.userId;
    }
}
