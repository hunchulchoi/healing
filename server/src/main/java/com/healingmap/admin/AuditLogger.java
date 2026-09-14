package com.healingmap.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class AuditLogger {

    private static final ObjectMapper om = new ObjectMapper();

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
                    adminId, targetType, targetId, action, om.writeValueAsString(summary));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
