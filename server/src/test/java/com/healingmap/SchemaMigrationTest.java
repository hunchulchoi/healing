package com.healingmap;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.*;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

@Testcontainers
class SchemaMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private static Connection conn;

    @BeforeAll
    static void migrate() throws SQLException {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration", "classpath:db/seed")
                .cleanDisabled(false)
                .load()
                .migrate();
        conn = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    @Test
    void allTablesExist() throws SQLException {
        Set<String> tables = new HashSet<>();
        ResultSet rs = conn.getMetaData().getTables(null, "public", null, new String[]{"TABLE"});
        while (rs.next()) tables.add(rs.getString("TABLE_NAME"));
        assertThat(tables).contains(
                "regions", "shops", "shop_photos", "business_hours",
                "admin_users", "audit_logs", "reports");
    }

    @Test
    void shopStatusRejectsInvalidValue() {
        assertThatThrownBy(() -> {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("INSERT INTO shops (region_id, name, phone, status) " +
                        "VALUES (NULL, 'x', '000', 'BOGUS')");
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void auditLogsBlockUpdateAndDelete() {
        assertThatThrownBy(() -> {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("UPDATE audit_logs SET action='x' WHERE true");
            }
        }).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("DELETE FROM audit_logs WHERE true");
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void seedRegionsOnlyGoyangPaju() throws SQLException {
        ResultSet rs = conn.createStatement().executeQuery(
                "SELECT DISTINCT s.name FROM regions d " +
                "JOIN regions g ON d.parent_id = g.id " +
                "JOIN regions s ON g.parent_id = s.id WHERE d.level='dong'");
        Set<String> cities = new HashSet<>();
        while (rs.next()) cities.add(rs.getString(1));
        assertThat(cities).containsExactlyInAnyOrder("고양시", "파주시");
    }

    @Test
    void seedShopsUseFakeDataOnly() throws SQLException {
        ResultSet rs = conn.createStatement().executeQuery(
                "SELECT COUNT(*), COUNT(*) FILTER (WHERE phone LIKE '0507-%' OR phone LIKE '031-%') FROM shops");
        rs.next();
        // all seed phones must be clearly fake test numbers
        assertThat(rs.getInt(1)).isGreaterThan(0);
        assertThat(rs.getInt(2)).isEqualTo(rs.getInt(1));
    }

    @Test
    void seedHasNonPublishedShopsHiddenFromPublic() throws SQLException {
        ResultSet rs = conn.createStatement().executeQuery(
                "SELECT COUNT(*) FROM shops WHERE status <> 'PUBLISHED'");
        rs.next();
        assertThat(rs.getInt(1)).isGreaterThan(0);
    }

    @Test
    void seedHasHoursAndPhotosAndAdmin() throws SQLException {
        for (String t : new String[]{"business_hours", "shop_photos", "admin_users"}) {
            ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM " + t);
            rs.next();
            assertThat(rs.getInt(1)).as(t).isGreaterThan(0);
        }
    }

    @Test
    void shopRegionMustBeDongLevel() throws SQLException {
        // get a non-dong region id
        ResultSet rs = conn.createStatement().executeQuery(
                "SELECT id FROM regions WHERE level <> 'dong' LIMIT 1");
        rs.next();
        long siId = rs.getLong(1);
        assertThatThrownBy(() -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO shops (region_id, name, phone, status) VALUES (?, 'x', '0507-0000-0000', 'DRAFT')")) {
                ps.setLong(1, siId);
                ps.executeUpdate();
            }
        }).isInstanceOf(SQLException.class);
    }
}
