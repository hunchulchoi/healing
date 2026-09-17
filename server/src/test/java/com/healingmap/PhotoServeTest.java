package com.healingmap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PhotoServeTest extends AbstractIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Value("${app.photo-dir:uploads}") String photoDir;

    private Path rootPath;
    private Path testFilePath;
    private static final String TEST_KEY = "test/served-sample.jpg";

    @BeforeEach
    void setUpFile() throws Exception {
        rootPath = Paths.get(photoDir).toAbsolutePath().normalize();
        testFilePath = rootPath.resolve(TEST_KEY).normalize();
        Files.createDirectories(testFilePath.getParent());
        Files.write(testFilePath, "fake-image-binary-data".getBytes());
    }

    @AfterEach
    void tearDownFile() throws Exception {
        if (testFilePath != null && Files.exists(testFilePath)) {
            Files.deleteIfExists(testFilePath);
            Files.deleteIfExists(testFilePath.getParent());
        }
    }

    private Long getShopId(String name) {
        return jdbc.queryForObject("SELECT id FROM shops WHERE name=?", Long.class, name);
    }

    @Test
    void servesPublicShopPhotoWithHeaders() throws Exception {
        Long shopId = getShopId("가상테라피A"); // PUBLISHED
        jdbc.update("INSERT INTO shop_photos (shop_id, storage_key, mime_type, size_bytes, is_primary, sort_order) " +
                "VALUES (?, ?, 'image/jpeg', 100, false, 99)", shopId, TEST_KEY);

        mvc.perform(get("/photos/" + TEST_KEY))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(header().string("Cache-Control", "public, max-age=86400"))
                .andExpect(header().string("Content-Length", "22"))
                .andExpect(content().bytes("fake-image-binary-data".getBytes()));
    }

    @Test
    void blocksNonPublishedShopPhoto() throws Exception {
        Long shopId = getShopId("가상힐링D"); // SUSPENDED
        jdbc.update("INSERT INTO shop_photos (shop_id, storage_key, mime_type, size_bytes, is_primary, sort_order) " +
                "VALUES (?, ?, 'image/jpeg', 100, false, 99)", shopId, TEST_KEY);

        mvc.perform(get("/photos/" + TEST_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void blocksInvisibleRegionShopPhoto() throws Exception {
        Long shopId = getShopId("가상테라피A");
        jdbc.update("INSERT INTO shop_photos (shop_id, storage_key, mime_type, size_bytes, is_primary, sort_order) " +
                "VALUES (?, ?, 'image/jpeg', 100, false, 99)", shopId, TEST_KEY);

        // Hide region
        jdbc.update("UPDATE regions SET is_visible=false WHERE id=(SELECT region_id FROM shops WHERE id=?)", shopId);

        mvc.perform(get("/photos/" + TEST_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void blocksFileNotInDatabase() throws Exception {
        // File exists on disk, but not associated with any shop in DB
        mvc.perform(get("/photos/" + TEST_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void blocksNonExistentFile() throws Exception {
        mvc.perform(get("/photos/non-existent.jpg"))
                .andExpect(status().isNotFound());
    }

    @Test
    void servesPublishedDevSeedPlaceholder() throws Exception {
        Long shopId = getShopId("가상테라피A");
        String key = jdbc.queryForObject(
                "SELECT storage_key FROM shop_photos WHERE shop_id=? ORDER BY sort_order LIMIT 1",
                String.class, shopId);

        org.assertj.core.api.Assertions.assertThat(key).matches("seed/shop-\\d{2}\\.jpg");

        byte[] body = mvc.perform(get("/photos/" + key))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(header().string("Cache-Control", "public, max-age=86400"))
                .andReturn().getResponse().getContentAsByteArray();

        org.assertj.core.api.Assertions.assertThat(body).hasSizeGreaterThan(1000);
        org.assertj.core.api.Assertions.assertThat(body[0]).isEqualTo((byte) 0xFF);
        org.assertj.core.api.Assertions.assertThat(body[1]).isEqualTo((byte) 0xD8);
    }

    @Test
    void servesDistinctPlaceholdersPerShop() throws Exception {
        Long a = getShopId("가상테라피A");
        Long b = getShopId("가상스웨디시B");
        String keyA = jdbc.queryForObject(
                "SELECT storage_key FROM shop_photos WHERE shop_id=? ORDER BY sort_order LIMIT 1",
                String.class, a);
        String keyB = jdbc.queryForObject(
                "SELECT storage_key FROM shop_photos WHERE shop_id=? ORDER BY sort_order LIMIT 1",
                String.class, b);

        org.assertj.core.api.Assertions.assertThat(keyA).isNotEqualTo(keyB);

        byte[] bodyA = mvc.perform(get("/photos/" + keyA))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andReturn().getResponse().getContentAsByteArray();
        byte[] bodyB = mvc.perform(get("/photos/" + keyB))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andReturn().getResponse().getContentAsByteArray();

        org.assertj.core.api.Assertions.assertThat(bodyA).isNotEqualTo(bodyB);
    }

    @Test
    void servesOneToOneShopImagesWithoutCycling() throws Exception {
        var keys = jdbc.queryForList(
                "SELECT p.storage_key FROM shop_photos p " +
                "JOIN shops s ON p.shop_id=s.id " +
                "JOIN regions r ON s.region_id=r.id " +
                "WHERE p.storage_key LIKE 'seed/shop-%' " +
                "AND s.status='PUBLISHED' AND r.is_visible " +
                "ORDER BY p.storage_key",
                String.class);
        org.assertj.core.api.Assertions.assertThat(keys).isNotEmpty();
        org.assertj.core.api.Assertions.assertThat(keys).doesNotHaveDuplicates();

        java.util.Set<Integer> hashes = new java.util.HashSet<>();
        for (String key : keys) {
            byte[] body = mvc.perform(get("/photos/" + key))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                    .andReturn().getResponse().getContentAsByteArray();
            hashes.add(java.util.Arrays.hashCode(body));
        }
        org.assertj.core.api.Assertions.assertThat(hashes).hasSize(keys.size());
    }

    @Test
    void blocksPathTraversal() throws Exception {
        // StrictHttpFirewall or our controller rejects path traversal attempts with 400 or 404
        mvc.perform(get("/photos/../pom.xml"))
                .andExpect(status().is4xxClientError());
        mvc.perform(get("/photos/%2E%2E%2Fpom.xml"))
                .andExpect(status().is4xxClientError());
    }
}
