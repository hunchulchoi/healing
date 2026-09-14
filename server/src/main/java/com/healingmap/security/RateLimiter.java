package com.healingmap.security;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Comparator;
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
        Deque<Long> q = events.get(key);
        if (q == null) {
            if (events.size() >= maxKeys) {
                evictIfNeeded(now);
                if (events.size() >= maxKeys) return false; // 맵 포화 — 신규 키 fail-closed
            }
            q = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        }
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
        if (events.size() < maxKeys) return; // 상한 도달 시에도 만료 키는 먼저 정리해 수용력 회복
        long cutoff = now - windowMillis;
        // 1) 윈도우 밖 이벤트 정리 후 빈 키 제거
        events.entrySet().removeIf(e -> {
            Deque<Long> q = e.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst() <= cutoff) q.pollFirst();
                return q.isEmpty();
            }
        });
        // 2) 그래도 초과면 가장 오래 쉰 키부터 상한까지 축소 — 전역 clear 금지(한도 리셋 우회 방지)
        int excess = events.size() - maxKeys;
        if (excess > 0) {
            events.entrySet().stream()
                    .sorted(Comparator.comparingLong(e -> lastSeen(e.getValue())))
                    .limit(excess)
                    .forEach(e -> events.remove(e.getKey(), e.getValue()));
        }
    }

    private static long lastSeen(Deque<Long> q) {
        synchronized (q) {
            return q.isEmpty() ? Long.MIN_VALUE : q.peekLast();
        }
    }
}
