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

    private static long dongId(String code) throws SQLException {
        PreparedStatement ps = conn.prepareStatement("SELECT id FROM regions WHERE code=?");
        ps.setString(1, code);
        ResultSet rs = ps.executeQuery();
        rs.next();
        return rs.getLong(1);
    }

    private static long insertDraftShop(long regionId) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO shops (region_id, name, address, phone) VALUES (?, ?, ?, ?) RETURNING id");
        ps.setLong(1, regionId);
        ps.setString(2, "가상테스트샵");
        ps.setString(3, "경기도 고양시 일산동구 가상로 1");
        ps.setString(4, "0507-0000-9999");
        ResultSet rs = ps.executeQuery();
        rs.next();
        return rs.getLong(1);
    }

    private static void expectSqlError(org.assertj.core.api.ThrowableAssert.ThrowingCallable c) {
        assertThatThrownBy(c).isInstanceOf(SQLException.class);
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
    void shopStatusRejectsInvalidValue() throws SQLException {
        long dong = dongId("41281110");
        expectSqlError(() -> {
            PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO shops (region_id, name, address, phone, status) VALUES (?, 'x', 'addr', '0507-0000-0000', 'BOGUS')");
            ps.setLong(1, dong);
            ps.executeUpdate();
        });
    }

    @Test
    void auditLogsBlockUpdateDeleteTruncate() {
        expectSqlError(() -> conn.createStatement().executeUpdate("UPDATE audit_logs SET action='x' WHERE true"));
        expectSqlError(() -> conn.createStatement().executeUpdate("DELETE FROM audit_logs WHERE true"));
        expectSqlError(() -> conn.createStatement().execute("TRUNCATE audit_logs"));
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
                "SELECT COUNT(*), COUNT(*) FILTER (WHERE phone LIKE '0507-%' " +
                "AND name LIKE '가상%' AND address LIKE '%가상%') FROM shops");
        rs.next();
        assertThat(rs.getInt(1)).isGreaterThan(0);
        assertThat(rs.getInt(2)).isEqualTo(rs.getInt(1));
    }

    @Test
    void seedHasNonPublishedShops() throws SQLException {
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
        ResultSet rs = conn.createStatement().executeQuery(
                "SELECT id FROM regions WHERE level <> 'dong' LIMIT 1");
        rs.next();
        expectSqlError(() -> insertDraftShop(rs.getLong(1)));
    }

    @Test
    void shopRegionMustBeGoyangOrPaju() throws SQLException {
        Statement st = conn.createStatement();
        st.executeUpdate("INSERT INTO regions (code, name, level) VALUES ('T0001', '가상외지역시', 'si')");
        st.executeUpdate("INSERT INTO regions (code, name, level, parent_id) VALUES ('T0002', '가상구', 'gu', (SELECT id FROM regions WHERE code='T0001'))");
        st.executeUpdate("INSERT INTO regions (code, name, level, parent_id) VALUES ('T0003', '가상동', 'dong', (SELECT id FROM regions WHERE code='T0002'))");
        try {
            expectSqlError(() -> insertDraftShop(dongId("T0003")));
        } finally {
            st.executeUpdate("DELETE FROM regions WHERE code IN ('T0001','T0002','T0003')");
        }
    }

    @Test
    void statusTransitionRules() throws SQLException {
        long shop = insertDraftShop(dongId("41281110"));

        // invalid: DRAFT -> PUBLISHED direct
        expectSqlError(() -> conn.createStatement().executeUpdate(
                "UPDATE shops SET status='PUBLISHED' WHERE id=" + shop));

        // valid chain: DRAFT->PENDING->APPROVED->PUBLISHED (approver required)
        conn.createStatement().executeUpdate("UPDATE shops SET status='PENDING' WHERE id=" + shop);
        conn.createStatement().executeUpdate(
                "UPDATE shops SET status='APPROVED', approved_by=(SELECT id FROM admin_users LIMIT 1), approved_at=now() WHERE id=" + shop);

        // PUBLISHED without approver fails even from APPROVED
        expectSqlError(() -> conn.createStatement().executeUpdate(
                "UPDATE shops SET status='PUBLISHED', approved_by=NULL, approved_at=NULL WHERE id=" + shop));

        conn.createStatement().executeUpdate("UPDATE shops SET status='PUBLISHED' WHERE id=" + shop);

        // PUBLISHED -> APPROVED direct invalid (must go SUSPENDED -> PENDING)
        expectSqlError(() -> conn.createStatement().executeUpdate(
                "UPDATE shops SET status='APPROVED' WHERE id=" + shop));

        // SUSPENDED -> PUBLISHED direct invalid
        conn.createStatement().executeUpdate("UPDATE shops SET status='SUSPENDED' WHERE id=" + shop);
        expectSqlError(() -> conn.createStatement().executeUpdate(
                "UPDATE shops SET status='PUBLISHED' WHERE id=" + shop));

        conn.createStatement().executeUpdate("DELETE FROM shops WHERE id=" + shop);
    }

    @Test
    void updatedAtRefreshes() throws Exception {
        long shop = insertDraftShop(dongId("41281110"));
        ResultSet r1 = conn.createStatement().executeQuery("SELECT updated_at FROM shops WHERE id=" + shop);
        r1.next();
        Timestamp t1 = r1.getTimestamp(1);
        Thread.sleep(50);
        conn.createStatement().executeUpdate("UPDATE shops SET name='가상테스트샵2' WHERE id=" + shop);
        ResultSet r2 = conn.createStatement().executeQuery("SELECT updated_at FROM shops WHERE id=" + shop);
        r2.next();
        assertThat(r2.getTimestamp(1)).isAfter(t1);
        conn.createStatement().executeUpdate("DELETE FROM shops WHERE id=" + shop);
    }

    @Test
    void extensionColumnsExist() throws SQLException {
        ResultSet rs = conn.getMetaData().getColumns(null, "public", "regions", "is_enabled");
        assertThat(rs.next()).isTrue();
        rs = conn.getMetaData().getColumns(null, "public", "shops", "partner_flag");
        assertThat(rs.next()).isTrue();
    }
}
