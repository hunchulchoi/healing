package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PublicFilterTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired javax.sql.DataSource ds;

    @Test
    void dongFilterReturnsOnlyThatDong() throws Exception {
        mvc.perform(get("/api/shops").param("dong", "41281110"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.dong_code=='41281110')]").exists())
                .andExpect(jsonPath("$[?(@.dong_code=='41461530')]").doesNotExist());
    }

    @Test
    void unknownDongReturnsEmptyList() throws Exception {
        var res = mvc.perform(get("/api/shops").param("dong", "99999999"))
                .andExpect(status().isOk())
                .andReturn();
        List<?> items = com.jayway.jsonpath.JsonPath.read(res.getResponse().getContentAsString(), "$");
        assertThat(items).isEmpty();
    }

    @Test
    void invisibleDongShopsHidden() throws Exception {
        // 행신동(is_visible=false)에 PUBLISHED 샵 추가 — 목록·상세 모두 비노출
        long shopId;
        try (var c = ds.getConnection(); var st = c.createStatement()) {
            st.executeUpdate(
                    "INSERT INTO shops (region_id, name, address, phone, status, approved_by, approved_at) " +
                    "SELECT id, '가상숨김샵', '경기도 고양시 덕양구 가상로 1', '0507-0000-0099', 'PUBLISHED', " +
                    "(SELECT id FROM admin_users LIMIT 1), now() FROM regions WHERE code='41285100'");
            var rs = st.executeQuery("SELECT id FROM shops WHERE name='가상숨김샵'");
            rs.next();
            shopId = rs.getLong(1);
        }
        mvc.perform(get("/api/shops"))
                .andExpect(jsonPath("$[?(@.name=='가상숨김샵')]").doesNotExist());
        mvc.perform(get("/api/shops").param("dong", "41285100"))
                .andExpect(jsonPath("$[?(@.name=='가상숨김샵')]").doesNotExist());
        mvc.perform(get("/api/shops/" + shopId)).andExpect(status().isNotFound());
    }

    @Test
    void equalExposureDeterministicSort() throws Exception {
        // 동일 노출: 이름순 정렬, 제휴 가중치 없음 — partner_flag=true 샵도 같은 순서 규칙
        try (var c = ds.getConnection(); var st = c.createStatement()) {
            st.executeUpdate(
                    "INSERT INTO shops (region_id, name, address, phone, status, approved_by, approved_at, partner_flag) " +
                    "SELECT id, '가상제휴샵', '경기도 고양시 일산동구 가상로 2', '0507-0000-0098', 'PUBLISHED', " +
                    "(SELECT id FROM admin_users LIMIT 1), now(), true FROM regions WHERE code='41281110'");
        }
        var res = mvc.perform(get("/api/shops").param("dong", "41281110"))
                .andExpect(status().isOk()).andReturn();
        List<String> names = com.jayway.jsonpath.JsonPath.read(
                res.getResponse().getContentAsString(), "$[*].name");
        // partner 샵이 먼저 오지 않음 — 순수 이름순
        assertThat(names).isSortedAccordingTo(String::compareTo);
    }

    @Test
    void listIncludesPrimaryPhotoKey() throws Exception {
        var res = mvc.perform(get("/api/shops")).andExpect(status().isOk()).andReturn();
        List<java.util.Map<String, Object>> items = com.jayway.jsonpath.JsonPath.read(
                res.getResponse().getContentAsString(), "$");
        assertThat(items).isNotEmpty();
        assertThat(items).allSatisfy(i ->
                assertThat((String) i.get("photo")).isNotBlank());
    }

    @Test
    void listAndDetailExposeSameShopSet() throws Exception {
        var res = mvc.perform(get("/api/shops")).andReturn();
        List<Integer> ids = com.jayway.jsonpath.JsonPath.read(
                res.getResponse().getContentAsString(), "$[*].id");
        assertThat(ids).isNotEmpty();
        for (int id : ids) {
            mvc.perform(get("/api/shops/" + id)).andExpect(status().isOk());
        }
    }
}
