package com.healingmap.security;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 인메모리 슬라이딩 윈도우 레이트 리미터. 키 수 상한(maxKeys)으로 메모리를 bounded로 유지한다.
public class RateLimiter {

    private static final int DEFAULT_MAX_KEYS = 10_000;

    private final int maxEvents;
    private final long windowMillis;
    private final int maxKeys;
    private final Clock clock;
    private final Map<String, Deque<Long>> events = new ConcurrentHashMap<>();

    public RateLimiter(int maxEvents, long windowMillis) {
        this(maxEvents, windowMillis, DEFAULT_MAX_KEYS, Clock.systemUTC());
    }

    public RateLimiter(int maxEvents, long windowMillis, int maxKeys, Clock clock) {
        this.maxEvents = maxEvents;
        this.windowMillis = windowMillis;
        this.maxKeys = maxKeys;
        this.clock = clock;
    }

    /** 이벤트 1건을 기록한다. 윈도우 내 허용량 초과 시 false. */
    public boolean tryAcquire(String key) {
        long now = clock.millis();
        Deque<Long> q = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        boolean allowed;
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() >= windowMillis) q.pollFirst();
            allowed = q.size() < maxEvents;
            if (allowed) q.addLast(now);
        }
        evictIfNeeded(now);
        return allowed;
    }

    private void evictIfNeeded(long now) {
        if (events.size() <= maxKeys) return;
        long cutoff = now - windowMillis;
        events.entrySet().removeIf(e -> {
            Deque<Long> q = e.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst() < cutoff) q.pollFirst();
                return q.isEmpty();
            }
        });
        // 만료 정리 후에도 초과면 — 메모리 보호를 위해 전부 버린다 (카운터만 손실)
        if (events.size() > maxKeys) events.clear();
    }
}
