package com.healingmap.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Component
public class AuditLogger {

    private static final ObjectMapper om = new ObjectMapper();

    // 민감 키는 값 전체를 지우고, 전화번호 패턴은 문자열 안에서 부분 마스킹한다 (tech-design §5)
    private static final Pattern SECRET_KEY =
            Pattern.compile("(?i).*(password|passwd|secret|token|credential|apikey|api_key).*");
    private static final Pattern PHONE_RE =
            Pattern.compile("(\\d{2,4}-)\\d{3,4}(-\\d{4})");
    private static final Pattern BARE_PHONE_RE =
            Pattern.compile("\\b(\\d{3})\\d{4,5}(\\d{4})\\b");

    private final JdbcTemplate jdbc;

    public AuditLogger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void log(String adminUsername, String targetType, long targetId, String action, Map<String, ?> summary) {
        try {
            Long adminId = jdbc.queryForObject(
                    "SELECT id FROM admin_users WHERE username=?", Long.class, adminUsername);
            jdbc.update(
                    "INSERT INTO audit_logs (admin_user_id, target_type, target_id, action, summary) VALUES (?,?,?,?,?::jsonb)",
                    adminId, targetType, targetId, action, om.writeValueAsString(sanitize(summary)));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static Object sanitize(Object value) {
        return sanitize(null, value);
    }

    @SuppressWarnings("unchecked")
    private static Object sanitize(String key, Object value) {
        if (key != null && SECRET_KEY.matcher(key).matches()) return "***";
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), sanitize(String.valueOf(k), v)));
            return out;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object v : list) out.add(sanitize(key, v));
            return out;
        }
        if (value instanceof String s) {
            return BARE_PHONE_RE.matcher(PHONE_RE.matcher(s).replaceAll("$1****$2"))
                    .replaceAll("$1****$2");
        }
        return value;
    }
}
