package com.healingmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Issue #16 — 보안 기본선: 헤더·CSRF·로그인 잠금·감사 마스킹·업로드 검증
class SecurityBaselineTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired javax.sql.DataSource ds;

    private org.springframework.mock.web.MockHttpSession login() throws Exception {
        MvcResult res = mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin-dev-only\"}"))
                .andExpect(status().isOk()).andReturn();
        return (org.springframework.mock.web.MockHttpSession) res.getRequest().getSession(false);
    }

    private long shopId(String name) throws Exception {
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT id FROM shops WHERE name=?")) {
            ps.setString(1, name);
            var rs = ps.executeQuery(); rs.next();
            return rs.getLong(1);
        }
    }

    private static byte[] encode(String format, int w, int h) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), format, bos);
        return bos.toByteArray();
    }

    // 최소 VP8L 비트스트림 청크를 가진 webp — 헤더만으로 차원을 선언한다
    private static byte[] webpVp8l(int w, int h) {
        byte[] b = new byte[26]; // 12 RIFF헤더 + 8 청크헤더 + 5 데이터 + 1 패딩
        System.arraycopy(new byte[]{'R','I','F','F'}, 0, b, 0, 4);
        putLe32(b, 4, b.length - 8);
        System.arraycopy(new byte[]{'W','E','B','P','V','P','8','L'}, 0, b, 8, 8);
        putLe32(b, 16, 5); // VP8L chunk size
        b[20] = 0x2F;      // VP8L 서명
        int bits = (w - 1) | ((h - 1) << 14);
        putLe32(b, 21, bits);
        return b;
    }

    // 최소 VP8(lossy) 비트스트림 청크 — 시작코드 9D 01 2A + 14bit 차원
    private static byte[] webpVp8(int w, int h) {
        byte[] b = new byte[30]; // 12 RIFF헤더 + 8 청크헤더 + 10 데이터
        System.arraycopy(new byte[]{'R','I','F','F'}, 0, b, 0, 4);
        putLe32(b, 4, b.length - 8);
        System.arraycopy(new byte[]{'W','E','B','P','V','P','8',' '}, 0, b, 8, 8);
        putLe32(b, 16, 10);
        b[23] = (byte) 0x9D; b[24] = 0x01; b[25] = 0x2A; // 시작코드
        b[26] = (byte) w; b[27] = (byte) (w >> 8);
        b[28] = (byte) h; b[29] = (byte) (h >> 8);
        return b;
    }

    // 비트스트림 없는 VP8X 컨테이너 — 거부되어야 한다
    private static byte[] webpVp8xOnly(int w, int h) {
        byte[] b = new byte[30];
        System.arraycopy(new byte[]{'R','I','F','F'}, 0, b, 0, 4);
        putLe32(b, 4, b.length - 8);
        System.arraycopy(new byte[]{'W','E','B','P','V','P','8','X'}, 0, b, 8, 8);
        putLe32(b, 16, 10);
        putLe24(b, 24, w - 1);
        putLe24(b, 27, h - 1);
        return b;
    }

    private static void putLe32(byte[] b, int off, int v) {
        b[off] = (byte) v; b[off + 1] = (byte) (v >> 8);
        b[off + 2] = (byte) (v >> 16); b[off + 3] = (byte) (v >> 24);
    }

    private static void putLe24(byte[] b, int off, int v) {
        b[off] = (byte) v; b[off + 1] = (byte) (v >> 8); b[off + 2] = (byte) (v >> 16);
    }

    @Test
    void securityHeadersPresentOnApiResponses() throws Exception {
        mvc.perform(get("/api/regions"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().exists("Content-Security-Policy"));
    }

    @Test
    void adminWriteWithoutCsrfTokenRejected() throws Exception {
        var session = login();
        mvc.perform(post("/api/admin/shops").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regionId\":1,\"name\":\"x\",\"address\":\"a\",\"phone\":\"0507-0000-0000\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginLocksOutAfterRepeatedFailures() throws Exception {
        // 존재하지 않는 계정 + 전용 IP로 격리 — per-IP 잠금이 다른 테스트의 127.0.0.1 로그인을 오염시키지 않게 한다
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/admin/auth/login").with(csrf())
                            .remoteAddress("10.7.7.7")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"lockprobe\",\"password\":\"bad\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .remoteAddress("10.7.7.7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"lockprobe\",\"password\":\"bad\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void accountLockSurvivesIpRotation() throws Exception {
        // 동일 계정으로 IP를 바꿔가며 5회 실패 → 새 IP에서도 잠금 유지
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/admin/auth/login").with(csrf())
                            .remoteAddress("10.9.9." + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"iprotate\",\"password\":\"bad\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .remoteAddress("10.9.9.99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"iprotate\",\"password\":\"bad\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void ipLockSurvivesUsernameRotation() throws Exception {
        // 동일 IP에서 계정을 바꿔가며 5회 실패 → 새 계정 시도도 잠금
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/admin/auth/login").with(csrf())
                            .remoteAddress("10.8.8.8")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"userotate" + i + "\",\"password\":\"bad\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/admin/auth/login").with(csrf())
                        .remoteAddress("10.8.8.8")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"userotate-new\",\"password\":\"bad\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void auditSummaryMasksPhoneNumber() throws Exception {
        var session = login();
        long regionId;
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT id FROM regions WHERE code='41281110'")) {
            var rs = ps.executeQuery(); rs.next();
            regionId = rs.getLong(1);
        }
        MvcResult created = mvc.perform(post("/api/admin/shops").with(csrf()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"regionId\":" + regionId + ",\"name\":\"가상마스킹샵\",\"address\":\"경기도 고양시 일산동구 가상로 1\",\"phone\":\"0507-1234-5678\"}"))
                .andExpect(status().isOk()).andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                created.getResponse().getContentAsString(), "$.id").toString());

        MvcResult logs = mvc.perform(get("/api/admin/audit-logs")
                        .param("targetType", "shop").param("targetId", String.valueOf(id))
                        .session(session))
                .andExpect(status().isOk()).andReturn();
        String body = logs.getResponse().getContentAsString();
        assertThat(body).doesNotContain("0507-1234-5678");
        assertThat(body).doesNotContain("경기도 고양시 일산동구 가상로 1");
        // 필드명은 유지하되 값은 전체 마스킹 (summary는 jsonb 이중 직렬화되므로 이스케이프 형태로 검증)
        assertThat(body).contains("\\\"phone\\\": \\\"***\\\"").contains("\\\"address\\\": \\\"***\\\"");
    }

    @Test
    void uploadRejectsUndecodableJpegMagic() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        // 매직만 있고 디코딩 불가한 바이트 → 거부
        byte[] fake = new byte[]{(byte)0xFF,(byte)0xD8,(byte)0xFF,(byte)0xE0,0,0,0,0,0,0};
        MockMultipartFile f = new MockMultipartFile("file", "x.jpg", "image/jpeg", fake);
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(f).with(csrf()).session(session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadAcceptsRealEncodedImages() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        MockMultipartFile png = new MockMultipartFile("file", "p.png", "image/png", encode("png", 8, 8));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(png).with(csrf()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mimeType").value("image/png"));
    }

    @Test
    void uploadRejectsDeclaredTypeMismatch() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        // 실제 PNG인데 image/jpeg로 선언 → 거부
        MockMultipartFile f = new MockMultipartFile("file", "p.png", "image/jpeg", encode("png", 8, 8));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(f).with(csrf()).session(session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void uploadRejectsWebpWithAbsurdDimensions() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        MockMultipartFile huge = new MockMultipartFile("file", "h.webp", "image/webp", webpVp8l(16384, 16384));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(huge).with(csrf()).session(session))
                .andExpect(status().isBadRequest());

        MockMultipartFile ok = new MockMultipartFile("file", "o.webp", "image/webp", webpVp8l(100, 100));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(ok).with(csrf()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mimeType").value("image/webp"));

        // lossy VP8 비트스트림도 허용 (byte 부호 확장 회귀 방지)
        MockMultipartFile lossy = new MockMultipartFile("file", "l.webp", "image/webp", webpVp8(640, 480));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(lossy).with(csrf()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mimeType").value("image/webp"));
    }

    @Test
    void uploadRejectsWebpContainerWithoutBitstream() throws Exception {
        var session = login();
        long shopId = shopId("가상테라피A");
        MockMultipartFile f = new MockMultipartFile("file", "x.webp", "image/webp", webpVp8xOnly(100, 100));
        mvc.perform(multipart("/api/admin/shops/" + shopId + "/photos").file(f).with(csrf()).session(session))
                .andExpect(status().isBadRequest());
    }
}
