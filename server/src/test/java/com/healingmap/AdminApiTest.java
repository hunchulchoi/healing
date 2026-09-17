package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;

    private org.springframework.mock.web.MockHttpSession login() throws Exception {
        MvcResult res = mvc.perform(post("/api/admin/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin-dev-only\"}"))
                .andExpect(status().isOk())
                .andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) res.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    @Test
    void unauthenticatedAdminRequestRejected() throws Exception {
        mvc.perform(get("/api/admin/shops")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/shops").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRejectsBadPassword() throws Exception {
        // 전용 IP로 격리 — per-IP 실패 카운터가 다른 테스트의 기본 IP 로그인에 누적되지 않게 한다
        mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .remoteAddress("10.6.6.6")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginThenListShopsThenLogout() throws Exception {
        var session = login();

        mvc.perform(get("/api/admin/shops").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='가상테라피A')]").exists());

        mvc.perform(post("/api/admin/auth/logout").with(csrf()).session(session))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/shops").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listShopsFiltersByStatusAndQuery() throws Exception {
        var session = login();
        mvc.perform(get("/api/admin/shops").param("status", "SUSPENDED").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='가상힐링D')]").exists())
                .andExpect(jsonPath("$[?(@.name=='가상테라피A')]").doesNotExist());
        mvc.perform(get("/api/admin/shops").param("q", "스웨디시").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='가상스웨디시B')]").exists());
    }

    @Test
    void createShopValidatesRequiredFieldsAndRegion() throws Exception {
        var session = login();

        // missing fields -> 400
        mvc.perform(post("/api/admin/shops").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        // invalid region id -> 400
        mvc.perform(post("/api/admin/shops").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regionId\":999999,\"name\":\"x\",\"address\":\"a\",\"phone\":\"0507-0000-0000\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUpdateShopAndHours() throws Exception {
        var session = login();
        long regionId = jdbcRegionId("41281110");

        MvcResult created = mvc.perform(post("/api/admin/shops").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"regionId":%d,"name":"가상신규샵","intro":"소개","address":"경기도 고양시 일산동구 가상로 77",
                                 "lat":37.65,"lng":126.77,"phone":"0507-0000-7777"}
                                """.formatted(regionId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long shopId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(created.getResponse().getContentAsString(), "$.id").toString());

        mvc.perform(put("/api/admin/shops/" + shopId).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"가상신규샵2\",\"intro\":\"수정\",\"address\":\"경기도 고양시 일산동구 가상로 78\",\"phone\":\"0507-0000-7778\",\"lat\":37.651,\"lng\":126.771}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("가상신규샵2"));

        mvc.perform(put("/api/admin/shops/" + shopId + "/hours").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"dayOfWeek":1,"openTime":"11:00","closeTime":"23:00","isClosed":false},
                                 {"dayOfWeek":2,"isClosed":true}]
                                """))
                .andExpect(status().isOk());

        mvc.perform(get("/api/admin/shops/" + shopId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("가상신규샵2"))
                .andExpect(jsonPath("$.hours[?(@.dayOfWeek==2 && @.isClosed==true)]").exists());
    }

    @Test
    void photoUploadValidatesMagicBytesAndSize() throws Exception {
        var session = login();
        long shopId = jdbcShopId("가상테라피A");

        // fake jpeg bytes (not real magic) -> 400
        MockMultipartFile bad = new MockMultipartFile("file", "x.jpg", "image/jpeg", "not-an-image".getBytes());
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(bad).with(csrf()).session(session))
                .andExpect(status().isBadRequest());

        // real jpeg (ImageIO 인코딩)
        var bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", bos);
        byte[] jpeg = bos.toByteArray();
        MockMultipartFile ok = new MockMultipartFile("file", "p.jpg", "image/jpeg", jpeg);
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(ok).with(csrf()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.mimeType").value("image/jpeg"));
    }

    @Test
    void photoOrderAndDelete() throws Exception {
        var session = login();
        long shopId = jdbcShopId("가상테라피A");
        // 샵당 seed 사진 1장 — 정렬 테스트용으로 추가 업로드
        var bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", bos);
        MockMultipartFile extra = new MockMultipartFile("file", "extra.jpg", "image/jpeg", bos.toByteArray());
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(extra).with(csrf()).session(session))
                .andExpect(status().isOk());

        MvcResult detail = mvc.perform(get("/api/admin/shops/" + shopId).session(session))
                .andExpect(status().isOk()).andReturn();
        java.util.List<Integer> photoIds = com.jayway.jsonpath.JsonPath.read(
                detail.getResponse().getContentAsString(), "$.photos[*].id");
        assertThat(photoIds).hasSizeGreaterThanOrEqualTo(2);

        // reorder: reverse + 대표사진 지정
        String body = "{\"order\":[" + photoIds.get(1) + "," + photoIds.get(0) + "],\"primaryId\":" + photoIds.get(1) + "}";
        mvc.perform(put("/api/admin/shops/" + shopId + "/photos/order").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        // incomplete order rejected
        mvc.perform(put("/api/admin/shops/" + shopId + "/photos/order").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"order\":[" + photoIds.get(0) + "]}"))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/admin/photos/" + photoIds.get(0)).with(csrf()).session(session))
                .andExpect(status().isOk());
    }

    @Test
    void statusTransitionFlowAndAutoRepend() throws Exception {
        var session = login();
        long shopId = jdbcShopId("가상마사지E"); // DRAFT

        // DRAFT -> PUBLISHED 직접 불가
        mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isBadRequest());

        // DRAFT->PENDING->APPROVED->PUBLISHED
        for (String st : new String[]{"PENDING", "APPROVED", "PUBLISHED"}) {
            mvc.perform(post("/api/admin/shops/" + shopId + "/status").with(csrf()).session(session)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + st + "\"}"))
                    .andExpect(status().isOk());
        }

        // PUBLISHED 샵 수정 → 자동 PENDING
        mvc.perform(put("/api/admin/shops/" + shopId).with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"가상마사지E\",\"address\":\"경기도 고양시 일산동구 식사동 가상로 9\",\"phone\":\"0507-0000-0005\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/shops/" + shopId).session(session))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void regionsListReturnsDongsOnly() throws Exception {
        var session = login();
        mvc.perform(get("/api/admin/regions").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.level=='dong')]").exists())
                .andExpect(jsonPath("$[?(@.level=='si')]").doesNotExist());
    }

    private long jdbcRegionId(String code) throws Exception {
        try (var c = dataSource().getConnection();
             var ps = c.prepareStatement("SELECT id FROM regions WHERE code=?")) {
            ps.setString(1, code);
            var rs = ps.executeQuery(); rs.next();
            return rs.getLong(1);
        }
    }

    private long jdbcShopId(String name) throws Exception {
        try (var c = dataSource().getConnection();
             var ps = c.prepareStatement("SELECT id FROM shops WHERE name=?")) {
            ps.setString(1, name);
            var rs = ps.executeQuery(); rs.next();
            return rs.getLong(1);
        }
    }

    @Autowired javax.sql.DataSource ds;
    private javax.sql.DataSource dataSource() { return ds; }
}
