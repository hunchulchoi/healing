package com.healingmap.pub;

import org.springframework.core.io.ClassPathResource;

import java.io.IOException;

/**
 * 데모 seed용 밝은 웰니스 사진.
 * 샵마다 전용 파일 1장(01–33) — 순환·캐스트 없음.
 */
final class DemoWellnessPhotos {

    static final int SHOP_IMAGE_COUNT = 33;

    private DemoWellnessPhotos() {}

    /** 샵 순번(1–33) → 동일 번호 이미지. 순환하지 않는다. */
    static int imageIndexForShop(int shopOrdinal) {
        if (shopOrdinal < 1 || shopOrdinal > SHOP_IMAGE_COUNT) {
            throw new IllegalArgumentException("shop ordinal out of range: " + shopOrdinal);
        }
        return shopOrdinal;
    }

    static String classpathAsset(int imageIndex) {
        return String.format("static/demo-wellness/%02d.jpg", imageIndexForShop(imageIndex));
    }

    static byte[] load(int imageIndex) throws IOException {
        var res = new ClassPathResource(classpathAsset(imageIndex));
        if (!res.exists()) {
            throw new IOException("missing demo wellness image " + imageIndex);
        }
        return res.getInputStream().readAllBytes();
    }

    /** storage_key {@code seed/shop-NN.jpg} → NN */
    static int parseShopKey(String key) {
        if (key == null || !key.matches("seed/shop-\\d{2}\\.jpg")) {
            throw new IllegalArgumentException("not a shop seed key: " + key);
        }
        int n = Integer.parseInt(key.substring("seed/shop-".length(), "seed/shop-".length() + 2));
        return imageIndexForShop(n);
    }
}
