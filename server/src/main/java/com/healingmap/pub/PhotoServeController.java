package com.healingmap.pub;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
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
        // 개발 seed: 샵마다 전용 가상 웰니스 사진 1장 (seed/shop-01.jpg … 33.jpg). 순환 없음.
        if (key.matches("seed/shop-\\d{2}\\.jpg")) {
            int imageIndex;
            try {
                imageIndex = DemoWellnessPhotos.parseShopKey(key);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            byte[] body;
            try {
                body = DemoWellnessPhotos.load(imageIndex);
            } catch (java.io.IOException e) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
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
