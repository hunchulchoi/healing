package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuditAndStatusTest extends AbstractIntegrationTest {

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
    void auditLogsEndpointListsRecords() throws Exception {
        var session = login();
        mvc.perform(get("/api/admin/audit-logs").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action=='STATUS')]").exists());
    }

    @Test
    void statusChangeWritesAuditAndApprover() throws Exception {
        var session = login();
        long shopId = shopId("가상아로마C"); // PENDING

        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isOk());

        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT approved_by, approved_at FROM shops WHERE id=?")) {
            ps.setLong(1, shopId);
            var rs = ps.executeQuery(); rs.next();
            assertThat(rs.getObject("approved_by")).isNotNull();
            assertThat(rs.getObject("approved_at")).isNotNull();
        }

        // SUSPENDED -> PUBLISHED 직접 재공개 차단
        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isBadRequest());
        assertThat(shopStatus(shopId)).isEqualTo("SUSPENDED");

        // 정지 후 공개 API 비노출
        mvc.perform(get("/api/shops/" + shopId)).andExpect(status().isNotFound());
    }

    @Test
    void operatorCannotChangeStatus() throws Exception {
        // OPERATOR 계정 생성
        try (var c = ds.getConnection(); var st = c.createStatement()) {
            st.executeUpdate(
                    "INSERT INTO admin_users (username, password_hash, display_name, role) " +
                    "SELECT 'op1', password_hash, '운영자', 'OPERATOR' FROM admin_users WHERE username='admin' " +
                    "ON CONFLICT (username) DO NOTHING");
        }
        var res = mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"op1\",\"password\":\"admin-dev-only\"}"))
                .andExpect(status().isOk()).andReturn();
        var opSession = (org.springframework.mock.web.MockHttpSession) res.getRequest().getSession(false);

        long shopId = shopId("가상마사지E");
        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(opSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PENDING\"}"))
                .andExpect(status().isForbidden());

        // OPERATOR도 일반 목록 조회는 가능
        mvc.perform(get("/api/admin/shops").session(opSession)).andExpect(status().isOk());
    }
}
