package com.healingmap;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.DriverManager;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class ProductionDemoBootstrapMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Test
    void migrationBootstrapsSixPublishedFakeWellnessShopsPerVisibleDong() throws Exception {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        try (var connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement()) {
            var result = statement.executeQuery(
                    "SELECT COUNT(*), COUNT(*) FILTER (WHERE status='PUBLISHED'), " +
                    "COUNT(*) FILTER (WHERE approved_by IS NOT NULL AND approved_at IS NOT NULL) FROM shops");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(33);
            assertThat(result.getInt(2)).isEqualTo(30);
            assertThat(result.getInt(3)).isEqualTo(30);

            result = statement.executeQuery(
                    "SELECT MIN(shop_count), MAX(shop_count) FROM (" +
                    "SELECT r.code, COUNT(*) AS shop_count FROM shops s JOIN regions r ON r.id=s.region_id " +
                    "WHERE s.status='PUBLISHED' GROUP BY r.code) counts");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(6);
            assertThat(result.getInt(2)).isEqualTo(6);

            result = statement.executeQuery(
                    "SELECT COUNT(*) FROM shop_photos WHERE storage_key LIKE 'seed/shop-%'");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(33);

            result = statement.executeQuery(
                    "SELECT COUNT(*) FROM shop_photos WHERE storage_key LIKE 'seed/wellness-%' OR storage_key LIKE 'seed/placeholder-%'");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(0);

            result = statement.executeQuery(
                    "SELECT COUNT(*) FROM (" +
                    "SELECT shop_id FROM shop_photos WHERE is_primary GROUP BY shop_id HAVING COUNT(*) > 1) d");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(0);

            // 샵당 사진 1장, 키는 shop-01 … shop-33 고유
            result = statement.executeQuery(
                    "SELECT COUNT(DISTINCT storage_key) FROM shop_photos WHERE storage_key LIKE 'seed/shop-%'");
            result.next();
            assertThat(result.getInt(1)).isEqualTo(33);

            result = statement.executeQuery("SELECT is_active FROM admin_users WHERE username='demo-seed'");
            result.next();
            assertThat(result.getBoolean(1)).isFalse();
        }
    }
}
