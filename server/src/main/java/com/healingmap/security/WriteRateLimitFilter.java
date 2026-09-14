package com.healingmap.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

// 관리자 API 쓰기 요청 제한 + 관리자 응답 no-store. SecurityConfig가 필터 체인에 직접 등록한다
// (@Component로 만들지 않음 — 서블릿 컨테이너 이중 등록·이중 카운트 방지).
public class WriteRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(WriteRateLimitFilter.class);
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final String ADMIN_PREFIX = "/api/admin/";
    // 로그인은 컨트롤러의 전용 시도 제한·잠금이 담당 — 여기서 이중 카운트하지 않는다
    private static final String LOGIN_PATH = "/api/admin/auth/login";

    private final RateLimiter limiter;

    public WriteRateLimitFilter(int writesPerMinute) {
        this.limiter = new RateLimiter(writesPerMinute, 60_000);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return !req.getRequestURI().startsWith(ADMIN_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (WRITE_METHODS.contains(req.getMethod()) && !LOGIN_PATH.equals(req.getRequestURI())) {
            String key = principalOrIp(req);
            if (!limiter.tryAcquire(key)) {
                log.warn("admin write rate limit exceeded key={} uri={}",
                        LogSafe.of(key), LogSafe.of(req.getRequestURI()));
                res.setStatus(429);
                res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                res.getOutputStream().write("{\"error\":\"too many requests\"}".getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
        res.setHeader("Cache-Control", "no-store");
        chain.doFilter(req, res);
    }

    private static String principalOrIp(HttpServletRequest req) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.isAuthenticated() && !(a instanceof AnonymousAuthenticationToken)) {
            return "user:" + a.getName();
        }
        return "ip:" + req.getRemoteAddr();
    }
}
