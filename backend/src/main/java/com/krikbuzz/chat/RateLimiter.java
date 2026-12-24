package com.krikbuzz.chat;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** At most `limit` actions per user in any `windowMs` window (a sliding window). */
public class RateLimiter {
    private final int limit;
    private final long windowMs;
    private final Map<Integer, Deque<Long>> byUser = new ConcurrentHashMap<>();

    public RateLimiter(int limit, long windowMs) {
        this.limit = limit;
        this.windowMs = windowMs;
    }

    public boolean allow(int userId, long nowMs) {
        Deque<Long> times = byUser.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && nowMs - times.peekFirst() >= windowMs) times.pollFirst();
            if (times.size() >= limit) return false;
            times.addLast(nowMs);
            return true;
        }
    }
}
