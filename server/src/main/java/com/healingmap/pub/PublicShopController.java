package com.healingmap.pub;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

// 공개 API: PUBLISHED만 노출 (문서03 §4). 지역 필터·정렬 규칙 상세는 Issue #9에서 확장.
@RestController
@RequestMapping("/api")
public class PublicShopController {

    private final JdbcTemplate jdbc;

    public PublicShopController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/regions")
    public List<Map<String, Object>> regions() {
        return jdbc.queryForList(
                "SELECT id, code, name, level, parent_id, sort_order FROM regions " +
                "WHERE is_visible ORDER BY sort_order, name");
    }

    @GetMapping("/shops")
    public List<Map<String, Object>> shops(@RequestParam(required = false) String dong) {
        StringBuilder sql = new StringBuilder(
                "SELECT s.id, s.name, s.lat, s.lng, s.address, s.road_address, s.phone, " +
                "r.code AS dong_code, r.name AS dong_name, " +
                "(SELECT p.storage_key FROM shop_photos p WHERE p.shop_id=s.id " +
                " ORDER BY p.is_primary DESC, p.sort_order LIMIT 1) AS photo " +
                "FROM shops s JOIN regions r ON s.region_id=r.id " +
                "WHERE s.status='PUBLISHED' AND r.is_visible");
        List<Object> args = new ArrayList<>();
        if (dong != null && !dong.isBlank()) {
            sql.append(" AND r.code=?");
            args.add(dong);
        }
        sql.append(" ORDER BY s.name");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    @GetMapping("/shops/{id}")
    public Map<String, Object> shop(@PathVariable long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT s.id, s.name, s.intro, s.address, s.road_address, s.lat, s.lng, s.phone, " +
                "r.code AS dong_code, r.name AS dong_name FROM shops s JOIN regions r ON s.region_id=r.id " +
                "WHERE s.id=? AND s.status='PUBLISHED' AND r.is_visible", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Map<String, Object> shop = new HashMap<>(rows.get(0));
        shop.put("photos", jdbc.queryForList(
                "SELECT storage_key, alt_text, is_primary FROM shop_photos " +
                "WHERE shop_id=? ORDER BY sort_order", id));
        shop.put("hours", jdbc.queryForList(
                "SELECT day_of_week AS \"dayOfWeek\", open_time AS \"openTime\", " +
                "close_time AS \"closeTime\", is_closed AS \"isClosed\", note " +
                "FROM business_hours WHERE shop_id=? ORDER BY day_of_week", id));
        return shop;
    }
}
