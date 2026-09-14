package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired javax.sql.DataSource ds;

    private org.springframework.mock.web.MockHttpSession login() throws Exception {
        var res = mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin-dev-only\"}"))
                .andExpect(status().isOk()).andReturn();
        return (org.springframework.mock.web.MockHttpSession) res.getRequest().getSession(false);
    }

    private long shopId(String name) throws Exception {
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT id FROM shops WHERE name=?")) {
            ps.setString(1, name);
            var rs = ps.executeQuery(); rs.next();
            return rs.getLong(1);
        }
    }

    private String shopStatus(long id) throws Exception {
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT status FROM shops WHERE id=?")) {
            ps.setLong(1, id);
            var rs = ps.executeQuery(); rs.next();
            return rs.getString(1);
        }
    }

    @Test
    void publicReportSubmit() throws Exception {
        long shopId = shopId("가상테라피A");
        // 공개 신고 — CSRF 면제 경로
        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"FALSE_INFO\",\"detail\":\"가상 신고\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists());

        // invalid reason -> 400
        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"BOGUS\"}"))
                .andExpect(status().isBadRequest());

        // unknown shop -> 404
        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":999999,\"reason\":\"OTHER\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void reportRateLimit() throws Exception {
        long shopId = shopId("가상테라피A");
        // 전용 IP로 격리 — 다른 테스트의 신고가 카운트에 섞이지 않게
        var uniqueIp = (org.springframework.test.web.servlet.request.RequestPostProcessor)
                req -> { req.setRemoteAddr("10.99.99.99"); return req; };
        for (int i = 0; i < 10; i++) {
            mvc.perform(post("/api/reports").with(uniqueIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"shopId\":" + shopId + ",\"reason\":\"OTHER\"}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/reports").with(uniqueIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"OTHER\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void adminReviewTempHideFlow() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A"); // PUBLISHED

        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"CLOSED\",\"detail\":\"폐업 의심\"}"))
                .andExpect(status().isOk());

        // 목록 조회
        var res = mvc.perform(get("/api/admin/reports").param("status", "RECEIVED").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.reason=='CLOSED')]").exists())
                .andReturn();
        java.util.List<Integer> ids = com.jayway.jsonpath.JsonPath.read(
                res.getResponse().getContentAsString(),
                "$[?(@.shop_id==" + shopId + ")].id");
        Integer reportId = ids.get(0);

        // TEMP_HIDE → 같은 트랜잭션에서 샵 SUSPENDED
        mvc.perform(put("/api/admin/reports/" + reportId).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"action\":\"TEMP_HIDE\"}"))
                .andExpect(status().isOk());
        assertThat(shopStatus(shopId)).isEqualTo("SUSPENDED");

        // 공개 API 비노출
        mvc.perform(get("/api/shops/" + shopId)).andExpect(status().isNotFound());

        // audit에 기록
        mvc.perform(get("/api/admin/audit-logs").param("targetType", "report").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action=='REPORT_RESOLVE')]").exists());
    }

    @Test
    void dismissFlow() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"OTHER\"}"))
                .andExpect(status().isOk());
        var res = mvc.perform(get("/api/admin/reports").param("status", "RECEIVED").session(session))
                .andReturn();
        java.util.List<Integer> ids = com.jayway.jsonpath.JsonPath.read(
                res.getResponse().getContentAsString(),
                "$[?(@.shop_id==" + shopId + ")].id");
        Integer reportId = ids.get(0);

        mvc.perform(put("/api/admin/reports/" + reportId).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISMISSED\",\"action\":\"DISMISS\"}"))
                .andExpect(status().isOk());
        assertThat(shopStatus(shopId)).isEqualTo("PUBLISHED"); // 숨김 없음

        // 재처리 차단
        mvc.perform(put("/api/admin/reports/" + reportId).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"action\":\"TEMP_HIDE\"}"))
                .andExpect(status().isConflict());

        // 잘못된 조합 차단 (새 신고로 검증)
        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopId\":" + shopId + ",\"reason\":\"OTHER\"}"))
                .andExpect(status().isOk());
        var res2 = mvc.perform(get("/api/admin/reports").param("status", "RECEIVED").session(session))
                .andReturn();
        Integer reportId2 = com.jayway.jsonpath.JsonPath.<java.util.List<Integer>>read(
                res2.getResponse().getContentAsString(),
                "$[?(@.shop_id==" + shopId + ")].id").get(0);
        mvc.perform(put("/api/admin/reports/" + reportId2).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISMISSED\",\"action\":\"TEMP_HIDE\"}"))
                .andExpect(status().isBadRequest());
    }
}
