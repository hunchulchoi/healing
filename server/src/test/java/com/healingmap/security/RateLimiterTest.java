package com.healingmap.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.*;

// Issue #16 — 키 맵 포화 시 만료 키 정리 회귀 검증 (결정적 Clock)
class RateLimiterTest {

    private static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-09-14T00:00:00Z");
        void advanceMillis(long ms) { now = now.plusMillis(ms); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public long millis() { return now.toEpochMilli(); }
    }

    @Test
    void expiredKeysPurgedWhenMapAtCapacity() {
        MutableClock clock = new MutableClock();
        // 윈도우 60초, 키당 1회, 키 상한 3
        RateLimiter rl = new RateLimiter(1, 60_000, 3, clock);
        assertThat(rl.tryAcquire("k1")).isTrue();
        assertThat(rl.tryAcquire("k2")).isTrue();
        assertThat(rl.tryAcquire("k3")).isTrue();
        // 맵 포화 상태에서 만료 전 신규 키는 거부(fail-closed 유지)
        assertThat(rl.tryAcquire("k4")).isFalse();

        // 윈도우 경과 → 만료 키 정리 후 신규 키 수용 가능해야 한다
        clock.advanceMillis(61_000);
        assertThat(rl.tryAcquire("k4")).isTrue();
    }

    @Test
    void activeKeysNeverClearedWhenSaturated() {
        MutableClock clock = new MutableClock();
        RateLimiter rl = new RateLimiter(1, 60_000, 3, clock);
        assertThat(rl.tryAcquire("k1")).isTrue();
        assertThat(rl.tryAcquire("k2")).isTrue();
        assertThat(rl.tryAcquire("k3")).isTrue();

        // 활성 한도가 살아있는 동안 신규 키는 계속 거부
        assertThat(rl.tryAcquire("k4")).isFalse();
        assertThat(rl.tryAcquire("k5")).isFalse();

        // 기존 키의 활성 한도는 정리 과정에서 지워지지 않는다
        assertThat(rl.tryAcquire("k1")).isFalse();
        assertThat(rl.tryAcquire("k2")).isFalse();
        assertThat(rl.tryAcquire("k3")).isFalse();
    }

    @Test
    void partiallyExpiredMapRecoversOnlyExpired() {
        MutableClock clock = new MutableClock();
        RateLimiter rl = new RateLimiter(1, 60_000, 2, clock);
        assertThat(rl.tryAcquire("old")).isTrue();
        clock.advanceMillis(61_000);          // old 만료
        assertThat(rl.tryAcquire("live")).isTrue(); // live는 새 윈도우에 활성
        // old 만료 + live 활성 → 신규 키 1개 수용 가능
        assertThat(rl.tryAcquire("new")).isTrue();
        // 여전히 포화 → 추가 신규는 거부, live 한도도 유지
        assertThat(rl.tryAcquire("new2")).isFalse();
        assertThat(rl.tryAcquire("live")).isFalse();
    }
}
