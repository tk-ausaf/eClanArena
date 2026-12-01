package com.clanarena.notification;

import com.clanarena.auth.CurrentUser;
import com.clanarena.common.ApiException;
import com.clanarena.common.Dto;
import com.clanarena.common.PageResponse;
import com.clanarena.common.Repos;
import com.clanarena.config.AppProperties;
import com.clanarena.user.User;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * In-app feed for every event, plus email for the events a player must act on (section 14).
 * Email defaults: JOIN_REQUEST_RECEIVED, JOIN_REQUEST_DECIDED, TOURNAMENT_INVITE, ENTRY_DECIDED, LINEUP_DUE,
 * OWNER_INVITE; RESULT_RECORDED only when the player opted in.
 */
@Service
public class NotificationService {
    private final MongoTemplate mongo;
    private final Repos.NotificationRepo repo;
    private final Repos.UserRepo users;
    private final EmailQueue email;
    private final AppProperties props;

    public NotificationService(MongoTemplate mongo, Repos.NotificationRepo repo, Repos.UserRepo users, EmailQueue email,
                               AppProperties props) {
        this.mongo = mongo;
        this.repo = repo;
        this.users = users;
        this.email = email;
        this.props = props;
    }

    public void notify(Collection<String> userIds, String type, String text, String link, Map<String, Object> payload) {
        for (String uid : new LinkedHashSet<>(userIds)) {
            if (uid == null) continue;
            Notification n = new Notification();
            n.userId = uid;
            n.type = type;
            n.text = text;
            n.link = link;
            n.payload = payload;
            n.createdAt = Instant.now();
            repo.save(n);
            users.findById(uid).ifPresent(u -> maybeEmail(u, type, text, link));
        }
    }

    public void notifyOne(String userId, String type, String text, String link, Map<String, Object> payload) {
        notify(java.util.List.of(userId), type, text, link, payload);
    }

    private void maybeEmail(User u, String type, String text, String link) {
        if (u.email == null || !"ACTIVE".equals(u.status)) return;
        User.NotificationPrefs p = u.notificationPrefs == null ? new User.NotificationPrefs() : u.notificationPrefs;
        boolean send = switch (type) {
            case "JOIN_REQUEST_RECEIVED", "LINEUP_DUE" -> true;
            case "JOIN_REQUEST_DECIDED" -> p.joinRequestDecisions;
            case "TOURNAMENT_INVITE", "ENTRY_DECIDED" -> p.tournamentInvites;
            case "RESULT_RECORDED", "RESULT_EDITED" -> p.resultsRecorded;
            default -> false;
        };
        if (!send) return;
        String url = link == null ? props.baseUrl() : props.baseUrl() + link;
        email.enqueue(u.email, props.brandName() + ": " + text, text + "\n\n" + url + "\n\n"
                + "You can change email alerts in Settings.");
    }

    public void sendEmail(String to, String subject, String body) {
        email.enqueue(to, props.brandName() + ": " + subject, body);
    }

    // ---- feed ----

    public Dto.NotificationPage feed(boolean unreadOnly, Integer page, Integer size) {
        String uid = CurrentUser.requireId();
        int p = PageResponse.clampPage(page), s = PageResponse.clampSize(size);
        Criteria c = Criteria.where("userId").is(uid);
        if (unreadOnly) c = c.and("read").is(false);
        Query q = Query.query(c);
        long total = mongo.count(q, Notification.class);
        q.with(Sort.by(Sort.Direction.DESC, "createdAt")).skip((long) p * s).limit(s);
        var items = mongo.find(q, Notification.class).stream().map(NotificationService::dto).toList();
        return new Dto.NotificationPage(items, p, s, total, repo.countByUserIdAndReadFalse(uid));
    }

    public long unreadCount() {
        return repo.countByUserIdAndReadFalse(CurrentUser.requireId());
    }

    public void markAllRead() {
        String uid = CurrentUser.requireId();
        mongo.updateMulti(Query.query(Criteria.where("userId").is(uid).and("read").is(false)),
                Update.update("read", true), Notification.class);
    }

    public void markRead(String id) {
        String uid = CurrentUser.requireId();
        var r = mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("userId").is(uid)),
                Update.update("read", true), Notification.class);
        if (r.getMatchedCount() == 0) throw ApiException.notFound("Notification");
    }

    static Dto.NotificationDto dto(Notification n) {
        return new Dto.NotificationDto(n.id, n.type, n.text, n.link, n.read, n.createdAt);
    }
}
