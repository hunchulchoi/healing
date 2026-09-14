package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Issue #16 — 관리자 쓰기/로그인 요청 제한 (작은 한도로 격리 검증)
@TestPropertySource(properties = {
        "app.security.admin-write-rate-limit=3",
        "app.security.login-attempt-rate-limit=4"
})
class AdminWriteRateLimitTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired javax.sql.DataSource ds;

    @Test
    void adminWritesRateLimitedButReadsAllowed() throws Exception {
        var res = mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin-dev-only\"}"))
                .andExpect(status().isOk()).andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) res.getRequest().getSession(false);

        long regionId;
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT id FROM regions WHERE code='41281110'")) {
            var rs = ps.executeQuery(); rs.next();
            regionId = rs.getLong(1);
        }
        String body = "[{\"id\":" + regionId + ",\"isVisible\":true,\"sortOrder\":1}]";

        for (int i = 0; i < 3; i++) {
            mvc.perform(put("/api/admin/regions").with(csrf()).session(session)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        mvc.perform(put("/api/admin/regions").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());

        // 읽기는 쓰기 한도와 무관
        mvc.perform(get("/api/admin/shops").session(session)).andExpect(status().isOk());
    }

    @Test
    void loginAttemptsRateLimitedPerMinute() throws Exception {
        // 잠금(5회) 도달 전 분당 시도 한도(4)가 먼저 429를 반환 — 전용 IP로 다른 로그인 테스트와 격리
        for (int i = 0; i < 4; i++) {
            mvc.perform(post("/api/admin/auth/login").with(csrf())
                            .remoteAddress("10.5.5.5")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"rateprobe\",\"password\":\"bad\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .remoteAddress("10.5.5.5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"rateprobe\",\"password\":\"bad\"}"))
                .andExpect(status().isTooManyRequests());
    }
}
