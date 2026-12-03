package com.eclanarena.notification;

import com.eclanarena.auth.CurrentUser;
import com.eclanarena.common.ApiException;
import com.eclanarena.common.Dto;
import com.eclanarena.common.Ids;
import com.eclanarena.common.PageResponse;
import com.eclanarena.common.Repos;
import com.eclanarena.config.AppProperties;
import com.eclanarena.user.User;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private final NotificationStream stream;

    public NotificationService(MongoTemplate mongo, Repos.NotificationRepo repo, Repos.UserRepo users, EmailQueue email,
                               AppProperties props, NotificationStream stream) {
        this.mongo = mongo;
        this.repo = repo;
        this.users = users;
        this.email = email;
        this.props = props;
        this.stream = stream;
    }

    /**
     * Same notification for many users: one insert for the feed, one query for the recipients, one insert for the
     * emails, then a live push to any open notification streams (after commit when inside a transaction).
     */
    public void notify(Collection<String> userIds, String type, String text, String link, Map<String, Object> payload) {
        Set<String> ids = new LinkedHashSet<>();
        for (String uid : userIds) if (Ids.valid(uid)) ids.add(uid);
        if (ids.isEmpty()) return;
        Instant now = Instant.now();
        List<Notification> batch = new ArrayList<>();
        for (String uid : ids) {
            Notification n = new Notification();
            n.userId = uid;
            n.type = type;
            n.text = text;
            n.link = link;
            n.payload = payload;
            n.createdAt = now;
            batch.add(n);
        }
        List<Notification> saved = new ArrayList<>(mongo.insertAll(batch));

        List<EmailQueue.Mail> mails = new ArrayList<>();
        for (User u : users.findByIdIn(ids)) {
            EmailQueue.Mail m = emailFor(u, type, text, link);
            if (m != null) mails.add(m);
        }
        email.enqueueAll(mails);

        afterCommit(() -> stream.pushNew(saved));
    }

    public void notifyOne(String userId, String type, String text, String link, Map<String, Object> payload) {
        if (userId != null) notify(List.of(userId), type, text, link, payload);
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }

    private EmailQueue.Mail emailFor(User u, String type, String text, String link) {
        if (u.email == null || !"ACTIVE".equals(u.status)) return null;
        User.NotificationPrefs p = u.notificationPrefs == null ? new User.NotificationPrefs() : u.notificationPrefs;
        boolean send = switch (type) {
            case "JOIN_REQUEST_RECEIVED", "LINEUP_DUE" -> true;
            case "JOIN_REQUEST_DECIDED" -> p.joinRequestDecisions;
            case "TOURNAMENT_INVITE", "ENTRY_DECIDED" -> p.tournamentInvites;
            case "RESULT_RECORDED", "RESULT_EDITED" -> p.resultsRecorded;
            default -> false;
        };
        if (!send) return null;
        String url = link == null ? props.baseUrl() : props.baseUrl() + link;
        return new EmailQueue.Mail(u.email, props.brandName() + ": " + text, text + "\n\n" + url + "\n\n"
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
        stream.pushUnread(uid); // keeps the badge in the user's other tabs in sync
    }

    public void markRead(String id) {
        String uid = CurrentUser.requireId();
        var r = mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("userId").is(uid)),
                Update.update("read", true), Notification.class);
        if (r.getMatchedCount() == 0) throw ApiException.notFound("Notification");
        stream.pushUnread(uid);
    }

    static Dto.NotificationDto dto(Notification n) {
        return new Dto.NotificationDto(n.id, n.type, n.text, n.link, n.read, n.createdAt);
    }
}
