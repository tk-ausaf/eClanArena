package com.eclanarena.notification;

import com.eclanarena.common.Repos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live notification push over Server-Sent Events. Emitters live in this process, which matches the single API
 * instance the platform runs; a second instance would need a shared fan-out (for example a Mongo change stream).
 *
 * Events: {@code notification} (a NotificationDto plus the unread count) and {@code unread} (just the count).
 * A comment line is sent every 25 seconds so proxies keep the connection open.
 */
@Component
public class NotificationStream {
    private static final Logger log = LoggerFactory.getLogger(NotificationStream.class);
    static final long TIMEOUT_MS = Duration.ofMinutes(30).toMillis();
    /** A user with many tabs open keeps at most this many streams; the oldest is closed first. */
    private static final int MAX_PER_USER = 6;

    private final Map<String, List<SseEmitter>> byUser = new ConcurrentHashMap<>();
    private final Repos.NotificationRepo repo;

    public NotificationStream(Repos.NotificationRepo repo) {
        this.repo = repo;
    }

    public SseEmitter open(String userId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        List<SseEmitter> list = byUser.compute(userId, (k, l) -> {
            List<SseEmitter> out = l == null ? new CopyOnWriteArrayList<>() : l;
            out.add(emitter);
            return out;
        });
        while (list.size() > MAX_PER_USER) {
            SseEmitter oldest = list.remove(0);
            oldest.complete();
        }
        Runnable cleanup = () -> remove(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(e -> cleanup.run());
        // tell the client how long to wait before reconnecting, and give it the current count straight away
        send(userId, emitter, SseEmitter.event().reconnectTime(5_000).name("unread")
                .data(Map.of("unread", repo.countByUserIdAndReadFalse(userId)), MediaType.APPLICATION_JSON));
        return emitter;
    }

    /** Pushes freshly created notifications to their recipients' open streams. */
    public void pushNew(List<Notification> notifications) {
        for (Notification n : notifications) {
            List<SseEmitter> list = byUser.get(n.userId);
            if (list == null || list.isEmpty()) continue;
            long unread = repo.countByUserIdAndReadFalse(n.userId);
            Map<String, Object> data = Map.of("notification", NotificationService.dto(n), "unread", unread);
            for (SseEmitter e : list) {
                send(n.userId, e, SseEmitter.event().id(n.id).name("notification").data(data, MediaType.APPLICATION_JSON));
            }
        }
    }

    /** Pushes the current unread count, e.g. after notifications were marked read in another tab. */
    public void pushUnread(String userId) {
        List<SseEmitter> list = byUser.get(userId);
        if (list == null || list.isEmpty()) return;
        long unread = repo.countByUserIdAndReadFalse(userId);
        for (SseEmitter e : list) {
            send(userId, e, SseEmitter.event().name("unread").data(Map.of("unread", unread), MediaType.APPLICATION_JSON));
        }
    }

    @Scheduled(fixedRate = 25_000, initialDelay = 25_000)
    public void heartbeat() {
        for (var entry : byUser.entrySet()) {
            for (SseEmitter e : entry.getValue()) send(entry.getKey(), e, SseEmitter.event().comment("hb"));
        }
    }

    public int openStreams() {
        int n = 0;
        for (List<SseEmitter> l : byUser.values()) n += l.size();
        return n;
    }

    private void send(String userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException ex) {
            // client went away; drop the emitter quietly
            log.debug("Dropping notification stream for {}: {}", userId, ex.getMessage());
            remove(userId, emitter);
            try {
                emitter.completeWithError(ex);
            } catch (RuntimeException ignored) {
                // already completed
            }
        }
    }

    private void remove(String userId, SseEmitter emitter) {
        byUser.computeIfPresent(userId, (k, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    /** Closes every stream on shutdown so the servlet container doesn't wait for them. */
    @jakarta.annotation.PreDestroy
    void shutdown() {
        List<SseEmitter> all = new ArrayList<>();
        byUser.values().forEach(all::addAll);
        byUser.clear();
        all.forEach(e -> {
            try {
                e.complete();
            } catch (RuntimeException ignored) {
                // already completed
            }
        });
    }
}
