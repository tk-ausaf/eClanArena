package com.eclanarena.common;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window limiter. One API instance is enough for the expected load; moving to a
 * shared store (Mongo or Redis) only needs a new implementation of these three methods.
 */
@Component
public class RateLimiter {
    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    /** Records a hit and returns true when the key is still within its limit. */
    public boolean tryAcquire(String key, int limit, Duration window) {
        long now = System.currentTimeMillis();
        long from = now - window.toMillis();
        Deque<Long> q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < from) q.pollFirst();
            if (q.size() >= limit) return false;
            q.addLast(now);
            return true;
        }
    }

    /** Checks without recording (used for failed-login counters). */
    public boolean isBlocked(String key, int limit, Duration window) {
        Deque<Long> q = windows.get(key);
        if (q == null) return false;
        long from = System.currentTimeMillis() - window.toMillis();
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < from) q.pollFirst();
            return q.size() >= limit;
        }
    }

    public void record(String key) {
        Deque<Long> q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addLast(System.currentTimeMillis());
        }
    }

    public void reset(String key) {
        windows.remove(key);
    }

    public void require(String key, int limit, Duration window) {
        if (!tryAcquire(key, limit, window)) throw tooMany();
    }

    public static ApiException tooMany() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many attempts. Try again in a few minutes.");
    }

    @Scheduled(fixedDelay = 600_000)
    void sweep() {
        long cutoff = System.currentTimeMillis() - Duration.ofHours(2).toMillis();
        windows.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast() < cutoff;
            }
        });
    }
}
