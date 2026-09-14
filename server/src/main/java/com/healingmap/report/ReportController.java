package com.healingmap.report;

import com.healingmap.admin.AuditLogger;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@RestController
public class ReportController {

    private static final int MAX_REPORTS_PER_HOUR = 10;
    private static final Set<String> REASONS =
            Set.of("FALSE_INFO", "INAPPROPRIATE_PHOTO", "CLOSED", "OTHER");
    private static final Set<String> ACTIONS = Set.of("NONE", "DISMISS", "TEMP_HIDE", "RESOLVE");

    private final JdbcTemplate jdbc;
    private final AuditLogger audit;
    private final Map<String, Deque<Instant>> reportLog = new ConcurrentHashMap<>();

    public ReportController(JdbcTemplate jdbc, AuditLogger audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record ReportRequest(
            @NotNull Long shopId,
            @NotBlank @Size(max = 30) String reason,
            @Size(max = 2000) String detail) {}

    @PostMapping("/api/reports")
    public ResponseEntity<?> submit(@Valid @RequestBody ReportRequest req, HttpServletRequest request) {
        if (!REASONS.contains(req.reason())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid reason");
        }
        String ip = request.getRemoteAddr();
        reportLog.compute(ip, (k, dq) -> {
            Deque<Instant> q = dq == null ? new ArrayDeque<>() : dq;
            Instant cutoff = Instant.now().minusSeconds(3600);
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) q.pollFirst();
            q.addLast(Instant.now());
            return q;
        });
        if (reportLog.get(ip).size() > MAX_REPORTS_PER_HOUR) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "report rate limit");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM shops WHERE id=? AND status='PUBLISHED'", Integer.class, req.shopId());
        if (exists == null || exists == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "shop not found");
        }
        Long id = jdbc.queryForObject(
                "INSERT INTO reports (shop_id, reason, detail) VALUES (?,?,?) RETURNING id",
                Long.class, req.shopId(), req.reason(), req.detail());
        return ResponseEntity.ok(Map.of("id", id));
    }

    @GetMapping("/api/admin/reports")
    @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> list(@RequestParam(required = false) String status) {
        if (status != null && !status.isBlank()) {
            return jdbc.queryForList(
                    "SELECT r.*, s.name AS shop_name FROM reports r JOIN shops s ON r.shop_id=s.id " +
                    "WHERE r.status=? ORDER BY r.id DESC", status);
        }
        return jdbc.queryForList(
                "SELECT r.*, s.name AS shop_name FROM reports r JOIN shops s ON r.shop_id=s.id " +
                "ORDER BY r.id DESC LIMIT 200");
    }

    public record ResolveRequest(@NotBlank String status, @NotBlank String action) {}

    // 신고 처리(숨김·기각 포함)는 ADMIN만 — 정지 권한과 동일 수준 (문서03 §4)
    @PutMapping("/api/admin/reports/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<?> resolve(@PathVariable long id,
                                     @Valid @RequestBody ResolveRequest req,
                                     Authentication auth) {
        // status/action 조합 일관성
        boolean consistent = switch (req.status()) {
            case "DISMISSED" -> "DISMISS".equals(req.action());
            case "RESOLVED"  -> Set.of("RESOLVE", "TEMP_HIDE", "NONE").contains(req.action());
            default -> false;
        };
        if (!consistent) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid status/action combination");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, shop_id, status FROM reports WHERE id=? FOR UPDATE", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"RECEIVED".equals(rows.get(0).get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already resolved");
        }
        long shopId = ((Number) rows.get(0).get("shop_id")).longValue();

        jdbc.update(
                "UPDATE reports SET status=?, action=?, resolved_by=(SELECT id FROM admin_users WHERE username=?), resolved_at=now() WHERE id=?",
                req.status(), req.action(), auth.getName(), id);

        // TEMP_HIDE: 같은 트랜잭션에서 샵 SUSPENDED (문서03 §4 / tech-design §4)
        // 원자적 조건 갱신 — 동시 상태 변경 시 덮어쓰기 방지
        if ("TEMP_HIDE".equals(req.action())) {
            int n = jdbc.update("UPDATE shops SET status='SUSPENDED', " +
                    "updated_by=(SELECT id FROM admin_users WHERE username=?) " +
                    "WHERE id=? AND status='PUBLISHED'", auth.getName(), shopId);
            if (n > 0) {
                audit.log(auth.getName(), "shop", shopId, "STATUS",
                        Map.of("from", "PUBLISHED", "to", "SUSPENDED", "via", "report " + id));
            }
        }
        audit.log(auth.getName(), "report", id, "REPORT_RESOLVE",
                Map.of("status", req.status(), "action", req.action(), "shopId", shopId));
        return ResponseEntity.ok(Map.of("ok", true));
    }
}
