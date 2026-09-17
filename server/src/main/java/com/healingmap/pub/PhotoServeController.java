package com.healingmap.pub;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;

// 로컬 스토리지 서빙 (dev/검수용). 운영은 S3+CDN으로 교체.
@RestController
public class PhotoServeController {

    private final Path root;
    private final JdbcTemplate jdbc;

    public PhotoServeController(@Value("${app.photo-dir:uploads}") String dir, JdbcTemplate jdbc) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
        this.jdbc = jdbc;
    }

    @GetMapping("/photos/**")
    public ResponseEntity<Resource> serve(jakarta.servlet.http.HttpServletRequest req) {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        if (!path.startsWith("/photos/")) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        String rawKey = path.substring("/photos/".length());
        String key;
        try {
            key = java.net.URLDecoder.decode(rawKey.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        Path target = root.resolve(key).normalize();
        // 심볼릭 링크 우회 차단: root 밖 실경로·링크 파일은 제공하지 않는다
        if (!target.startsWith(root) || !isPublicPhoto(key)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        // 개발 seed는 실제 업소 사진을 사용하지 않는다. 공개 샵에만 연결된 키를
        // 정적 안내 이미지로 제공해 상세 화면의 깨진 이미지를 막는다.
        if (key.matches("seed/(placeholder|wellness)-\\d+-[12]\\.jpg")) {
            String asset = key.startsWith("seed/wellness-")
                    ? "static/demo-wellness-placeholder.svg"
                    : "static/demo-shop-placeholder.svg";
            Resource placeholder = new ClassPathResource(asset);
            if (!placeholder.exists()) return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            // 샵별 hue-rotate로 동일 플레이스홀더가 반복돼 보이지 않게 변형
            String svg;
            try {
                svg = new String(placeholder.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("-(\\d+)-(\\d+)\\.jpg$").matcher(key);
            int hue = m.find()
                    ? (int) ((Long.parseLong(m.group(1)) * 53 + Long.parseLong(m.group(2)) * 17) % 360)
                    : 0;
            byte[] body = svg.replaceFirst("<svg ",
                    "<svg style=\"filter:hue-rotate(" + hue + "deg)\" ")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return ResponseEntity.ok()
                    .contentType(MediaType.valueOf("image/svg+xml"))
                    .contentLength(body.length)
                    .header("Cache-Control", "public, max-age=86400")
                    .body(new org.springframework.core.io.ByteArrayResource(body));
        }
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        String name = target.getFileName().toString().toLowerCase();
        MediaType type = name.endsWith(".png") ? MediaType.IMAGE_PNG
                : name.endsWith(".webp") ? MediaType.valueOf("image/webp")
                : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok()
                .contentType(type)
                .contentLength(target.toFile().length())
                .header("Cache-Control", "public, max-age=86400")
                .body(new FileSystemResource(target));
    }

    // 사진 URL을 직접 열어도 공개 샵·공개 지역에 연결된 파일만 제공한다.
    private boolean isPublicPhoto(String key) {
        Boolean visible = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM shop_photos p " +
                "JOIN shops s ON p.shop_id=s.id JOIN regions r ON s.region_id=r.id " +
                "WHERE p.storage_key=? AND s.status='PUBLISHED' AND r.is_visible)",
                Boolean.class, key);
        return Boolean.TRUE.equals(visible);
    }
}
