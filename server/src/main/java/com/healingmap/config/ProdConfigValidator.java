package com.healingmap.config;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

// 운영·검증(prod/staging) 프로필 fail-fast 검증. 필수 비밀정보·안전 플래그 누락 시 기동 자체를 중단한다.
@Component
@Profile({"prod", "staging"})
public class ProdConfigValidator {

    public ProdConfigValidator(Environment env) {
        List<String> problems = new ArrayList<>();
        requireNonBlank(env, problems, "spring.datasource.url");
        requireNonBlank(env, problems, "spring.datasource.username");
        requireNonBlank(env, problems, "spring.datasource.password");
        requireNonBlank(env, problems, "app.photo-dir");
        String photoDir = prop(env, "app.photo-dir");
        if (photoDir != null && !photoDir.isBlank()
                && !java.nio.file.Path.of(photoDir).isAbsolute()) {
            problems.add("app.photo-dir must be an absolute path in prod/staging");
        }
        if (!"true".equalsIgnoreCase(prop(env, "server.servlet.session.cookie.secure"))) {
            problems.add("server.servlet.session.cookie.secure must be true in prod/staging");
        }
        if (!"true".equalsIgnoreCase(prop(env, "spring.flyway.clean-disabled"))) {
            problems.add("spring.flyway.clean-disabled must be true in prod/staging");
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("prod/staging config invalid: " + String.join("; ", problems));
        }
    }

    private static void requireNonBlank(Environment env, List<String> problems, String key) {
        String v = prop(env, key);
        if (v == null || v.isBlank()) {
            problems.add(key + " is required in prod/staging");
        }
    }

    private static String prop(Environment env, String key) {
        try {
            return env.getProperty(key);
        } catch (IllegalArgumentException e) {
            return null; // 미해결 플레이스홀더(${ENV})는 누락으로 취급
        }
    }
}
