package com.healingmap.admin;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

// Issue #16 — 감사 summary 민감정보 정화 단위 검증
class AuditMaskingTest {

    @Test
    @SuppressWarnings("unchecked")
    void masksSecretLikeKeys() {
        var out = (Map<String, Object>) AuditLogger.sanitize(Map.of(
                "password", "p1", "apiToken", "t", "credential", "c", "name", "가상샵"));
        assertThat(out.get("password")).isEqualTo("***");
        assertThat(out.get("apiToken")).isEqualTo("***");
        assertThat(out.get("credential")).isEqualTo("***");
        assertThat(out.get("name")).isEqualTo("가상샵");
    }

    @Test
    @SuppressWarnings("unchecked")
    void masksPhoneInNestedDiff() {
        var out = (Map<String, Object>) AuditLogger.sanitize(Map.of(
                "changed", Map.of("phone", Map.of("from", "0507-1234-5678", "to", "010-9876-5432"))));
        var phone = (Map<String, Object>) ((Map<String, Object>) out.get("changed")).get("phone");
        assertThat((String) phone.get("from")).doesNotContain("1234");
        assertThat((String) phone.get("to")).doesNotContain("9876");
        assertThat((String) phone.get("from")).contains("****");
    }

    @Test
    void masksBarePhoneDigits() {
        var out = AuditLogger.sanitize(Map.of("memo", "연락처 01012345678 참고"));
        assertThat(out.toString()).doesNotContain("01012345678").contains("010****5678");
    }
}
