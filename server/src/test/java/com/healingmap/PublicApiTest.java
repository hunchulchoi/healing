package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PublicApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired javax.sql.DataSource ds;

    private long shopId(String name) throws Exception {
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT id FROM shops WHERE name=?")) {
            ps.setString(1, name);
            var rs = ps.executeQuery(); rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    void publicListShowsOnlyPublished() throws Exception {
        mvc.perform(get("/api/shops"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='가상테라피A')]").exists())
                .andExpect(jsonPath("$[?(@.name=='가상아로마C')]").doesNotExist())   // PENDING
                .andExpect(jsonPath("$[?(@.name=='가상힐링D')]").doesNotExist())   // SUSPENDED
                .andExpect(jsonPath("$[?(@.name=='가상마사지E')]").doesNotExist()); // DRAFT
    }

    @Test
    void publicDetailBlocksNonPublished() throws Exception {
        mvc.perform(get("/api/shops/" + shopId("가상테라피A")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("가상테라피A"))
                .andExpect(jsonPath("$.dong_code").value("41281110"))
                .andExpect(jsonPath("$.dong_name").value("마두동"))
                .andExpect(jsonPath("$.photos").isArray())
                .andExpect(jsonPath("$.hours").isArray())
                .andExpect(jsonPath("$.hours[0].dayOfWeek").exists());

        // 직접 URL 접근 차단: PENDING, SUSPENDED, DRAFT → 404
        mvc.perform(get("/api/shops/" + shopId("가상아로마C"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/shops/" + shopId("가상힐링D"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/shops/" + shopId("가상마사지E"))).andExpect(status().isNotFound());
    }

    @Test
    void publicEndpointsDoNotRequireAuth() throws Exception {
        mvc.perform(get("/api/regions")).andExpect(status().isOk());
    }
}
