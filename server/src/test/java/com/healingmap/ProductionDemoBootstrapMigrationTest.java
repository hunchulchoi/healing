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
    void migrationOnlyBootstrapsTheFiveFakeDemoShops() throws Exception {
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
            assertThat(result.getInt(1)).isEqualTo(5);
            assertThat(result.getInt(2)).isEqualTo(2);
            assertThat(result.getInt(3)).isEqualTo(2);

            result = statement.executeQuery("SELECT is_active FROM admin_users WHERE username='demo-seed'");
            result.next();
            assertThat(result.getBoolean(1)).isFalse();
        }
    }
}
