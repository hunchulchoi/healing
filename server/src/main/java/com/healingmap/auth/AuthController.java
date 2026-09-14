package com.healingmap.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/admin/auth")
public class AuthController {

    private static final int MAX_FAILURES = 5;
    private static final long LOCK_SECONDS = 300;

    private final AuthenticationManager authManager;
    private final JdbcTemplate jdbc;
    private final Map<String, FailCount> failures = new ConcurrentHashMap<>();

    private record FailCount(int count, Instant lockedUntil) {}

    public AuthController(AuthenticationManager authManager, JdbcTemplate jdbc) {
        this.authManager = authManager;
        this.jdbc = jdbc;
    }

    public record LoginRequest(String username, String password) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest request) {
        if (req.username() == null || req.password() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "missing credentials"));
        }
        String key = req.username() + "|" + request.getRemoteAddr();
        FailCount fc = failures.get(key);
        if (fc != null && fc.lockedUntil() != null && fc.lockedUntil().isAfter(Instant.now())) {
            return ResponseEntity.status(429).body(Map.of("error", "too many attempts"));
        }
        try {
            Authentication auth = authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.username(), req.password()));
            failures.remove(key);
            HttpSession session = request.getSession(true);
            // 세션 고정 방어: 인증 후 세션 ID 교체
            request.changeSessionId();
            SecurityContextHolder.getContext().setAuthentication(auth);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                    SecurityContextHolder.getContext());
            jdbc.update("UPDATE admin_users SET last_login_at=now() WHERE username=?", req.username());
            Map<String, Object> profile = jdbc.queryForMap(
                    "SELECT display_name, role FROM admin_users WHERE username=?", req.username());
            return ResponseEntity.ok(Map.of(
                    "displayName", profile.get("display_name"),
                    "role", profile.get("role")));
        } catch (BadCredentialsException e) {
            failures.compute(key, (k, cur) -> {
                int n = (cur == null ? 0 : cur.count()) + 1;
                return new FailCount(n, n >= MAX_FAILURES ? Instant.now().plusSeconds(LOCK_SECONDS) : null);
            });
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
}
