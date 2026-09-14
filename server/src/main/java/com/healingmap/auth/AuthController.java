package com.healingmap.auth;

import com.healingmap.security.LogSafe;
import com.healingmap.security.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/admin/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private static final int MAX_FAILURES = 5;
    private static final long LOCK_SECONDS = 300;
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final AuthenticationManager authManager;
    private final JdbcTemplate jdbc;
    // 계정 단위·IP 단위를 각각 bounded로 추적 — 한 차원을 바꿔도 다른 쪽 한도가 그대로 적용된다
    private final Map<String, FailCount> accountFailures = new ConcurrentHashMap<>();
    private final Map<String, FailCount> ipFailures = new ConcurrentHashMap<>();
    private final RateLimiter accountLimiter;
    private final RateLimiter ipLimiter;

    private record FailCount(int count, Instant lockedUntil, Instant lastAttempt) {}

    public AuthController(AuthenticationManager authManager, JdbcTemplate jdbc,
                          @Value("${app.security.login-attempt-rate-limit:30}") int attemptsPerMinute) {
        this.authManager = authManager;
        this.jdbc = jdbc;
        this.accountLimiter = new RateLimiter(attemptsPerMinute, 60_000);
        this.ipLimiter = new RateLimiter(attemptsPerMinute, 60_000);
    }

    public record LoginRequest(String username, String password) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest request) {
        if (req.username() == null || req.password() == null
                || req.username().length() > 100 || req.password().length() > 200) {
            return ResponseEntity.badRequest().body(Map.of("error", "missing credentials"));
        }
        String who = LogSafe.of(req.username());
        String ip = LogSafe.of(request.getRemoteAddr());
        String username = req.username();
        String remoteAddr = request.getRemoteAddr();
        if (!accountLimiter.tryAcquire(username) || !ipLimiter.tryAcquire(remoteAddr)) {
            log.warn("login attempt rate limit exceeded username={} ip={}", who, ip);
            return ResponseEntity.status(429).body(Map.of("error", "too many attempts"));
        }
        if (isLocked(accountFailures.get(username)) || isLocked(ipFailures.get(remoteAddr))) {
            log.warn("login rejected — locked username={} ip={}", who, ip);
            return ResponseEntity.status(429).body(Map.of("error", "too many attempts"));
        }
        try {
            Authentication auth = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.username(), req.password()));
            // 성공 시 계정 카운터만 초기화 — IP 카운터까지 지우면 유효 계정 성공으로 IP 한도 리셋이 가능해진다
            accountFailures.remove(username);
            HttpSession session = request.getSession(true);
            // 세션 고정 방어: 인증 후 세션 ID 교체
            request.changeSessionId();
            SecurityContextHolder.getContext().setAuthentication(auth);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    SecurityContextHolder.getContext());
            jdbc.update("UPDATE admin_users SET last_login_at=now() WHERE username=?", req.username());
            Map<String, Object> profile = jdbc.queryForMap(
                    "SELECT display_name, role FROM admin_users WHERE username=?", req.username());
            log.info("admin login success username={} ip={}", who, ip);
            return ResponseEntity.ok(Map.of(
                    "displayName", profile.get("display_name"),
                    "role", profile.get("role")));
        } catch (BadCredentialsException e) {
            boundFailureKeys(accountFailures);
            boundFailureKeys(ipFailures);
            recordFailure(accountFailures, username);
            recordFailure(ipFailures, remoteAddr);
            log.warn("admin login failed username={} ip={}", who, ip);
            return ResponseEntity.status(401).body(Map.of("error", "invalid credentials"));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return ResponseEntity.ok(Map.of("ok", true));
    }

    private static boolean isLocked(FailCount fc) {
        return fc != null && fc.lockedUntil() != null && fc.lockedUntil().isAfter(Instant.now());
    }

    // 실패 누적 — 잠금이 만료된 키는 카운트를 1부터 다시 시작해 공유 IP의 영구 잠금을 막는다
    private void recordFailure(Map<String, FailCount> map, String key) {
        Instant now = Instant.now();
        map.compute(key, (k, cur) -> {
            boolean stale = cur != null && cur.lockedUntil() != null && !cur.lockedUntil().isAfter(now);
            int n = (cur == null || stale) ? 1 : cur.count() + 1;
            return new FailCount(n,
                    n >= MAX_FAILURES ? now.plusSeconds(LOCK_SECONDS) : null, now);
        });
    }

    // 실패 카운터 맵 상한 — 만료·비잠금 키를 오래된 순으로 제거한다.
    // 활성 잠금 키는 절대 제거하지 않는다(잠금 우회 방지가 메모리 상한보다 우선).
    private void boundFailureKeys(Map<String, FailCount> map) {
        if (map.size() <= MAX_TRACKED_KEYS) return;
        Instant now = Instant.now();
        int excess = map.size() - MAX_TRACKED_KEYS;
        if (excess <= 0) return;
        map.entrySet().stream()
                .filter(e -> e.getValue().lockedUntil() == null
                        || e.getValue().lockedUntil().isBefore(now))
                .sorted(Comparator.comparingLong(e -> e.getValue().lastAttempt().toEpochMilli()))
                .limit(excess)
                .forEach(e -> map.remove(e.getKey(), e.getValue()));
    }
}
