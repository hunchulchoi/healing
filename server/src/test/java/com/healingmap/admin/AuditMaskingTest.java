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
        // phone 키는 값 전체 마스킹 — 원문 번호는 어떤 깊이에서도 남지 않는다
        var changed = (Map<String, Object>) out.get("changed");
        assertThat(changed.get("phone")).isEqualTo("***");
        assertThat(out.toString()).doesNotContain("1234").doesNotContain("9876");
    }

    @Test
    void masksBarePhoneDigits() {
        var out = AuditLogger.sanitize(Map.of("memo", "연락처 01012345678 참고"));
        assertThat(out.toString()).doesNotContain("01012345678").contains("010****5678");
    }

    @Test
    @SuppressWarnings("unchecked")
    void masksPiiFieldValuesButKeepsFieldNames() {
        var out = (Map<String, Object>) AuditLogger.sanitize(Map.of(
                "changed", Map.of(
                        "address", Map.of("from", "경기도 고양시 일산동구 가상로 1", "to", "경기도 파주시 가상로 2"),
                        "roadAddress", Map.of("from", "가상로 1", "to", "가상로 2"),
                        "intro", Map.of("from", "옛 소개", "to", "새 소개"),
                        "lat", Map.of("from", "37.123", "to", "37.456"),
                        "lng", Map.of("from", "126.123", "to", "126.456"),
                        "phone", Map.of("from", "0507-1234-5678", "to", "0507-9999-8888"),
                        "name", Map.of("from", "옛이름", "to", "새이름")),
                "repending", true));
        var changed = (Map<String, Object>) out.get("changed");
        // 민감 필드는 값 전체 마스킹 — 필드명은 감사 추적용으로 유지
        for (String k : new String[]{"address", "roadAddress", "intro", "lat", "lng", "phone"}) {
            assertThat(changed).containsKey(k);
            assertThat(changed.get(k)).isEqualTo("***");
        }
        // 비민감 필드(name)와 플래그는 원래 형태 유지
        var name = (Map<String, Object>) changed.get("name");
        assertThat(name.get("to")).isEqualTo("새이름");
        assertThat(out.get("repending")).isEqualTo(true);
    }

    @Test
    void masksPiiKeysAtAnyDepthAndCase() {
        var out = AuditLogger.sanitize(Map.of(
                "outer", Map.of("road_address", "가상로 1", "LAT", "37.1")));
        assertThat(out.toString()).doesNotContain("가상로 1").doesNotContain("37.1");
    }
}
