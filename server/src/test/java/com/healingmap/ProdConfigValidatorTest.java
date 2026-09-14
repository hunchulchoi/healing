package com.healingmap;

import com.healingmap.config.ProdConfigValidator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.*;

// Issue #16 — 운영 프로필 fail-fast 설정 검증
class ProdConfigValidatorTest {

    private MockEnvironment base() {
        return new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.internal:5432/healing")
                .withProperty("spring.datasource.username", "healing")
                .withProperty("spring.datasource.password", "prod-secret")
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("spring.flyway.clean-disabled", "true")
                .withProperty("app.photo-dir", "/var/lib/healing/photos");
    }

    @Test
    void passesWithCompleteProdConfig() {
        assertThatCode(() -> new ProdConfigValidator(base())).doesNotThrowAnyException();
    }

    @Test
    void failsWithoutDbPassword() {
        MockEnvironment env = base().withProperty("spring.datasource.password", "");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.password");
    }

    @Test
    void failsWithoutDatasourceUrl() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.username", "healing")
                .withProperty("spring.datasource.password", "prod-secret")
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("spring.flyway.clean-disabled", "true")
                .withProperty("app.photo-dir", "/var/lib/healing/photos");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url");
    }

    @Test
    void failsWhenSessionCookieNotSecure() {
        MockEnvironment env = base().withProperty("server.servlet.session.cookie.secure", "false");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cookie.secure");
    }

    @Test
    void failsWhenFlywayCleanEnabled() {
        MockEnvironment env = base().withProperty("spring.flyway.clean-disabled", "false");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("clean-disabled");
    }

    @Test
    void failsWithoutPhotoDir() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.internal:5432/healing")
                .withProperty("spring.datasource.username", "healing")
                .withProperty("spring.datasource.password", "prod-secret")
                .withProperty("server.servlet.session.cookie.secure", "true")
                .withProperty("spring.flyway.clean-disabled", "true");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.photo-dir");
    }

    @Test
    void failsWhenPhotoDirNotAbsolute() {
        MockEnvironment env = base().withProperty("app.photo-dir", "uploads");
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.photo-dir")
                .hasMessageContaining("absolute");
    }

    @Test
    void collectsAllViolationsAtOnce() {
        MockEnvironment env = new MockEnvironment();
        assertThatThrownBy(() -> new ProdConfigValidator(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.datasource.url")
                .hasMessageContaining("spring.datasource.password")
                .hasMessageContaining("cookie.secure");
    }
}
