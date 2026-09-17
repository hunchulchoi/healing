package com.healingmap.pub;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DemoWellnessPhotosTest {

    @Test
    void hasThirtyThreeDedicatedAssets() throws Exception {
        assertThat(DemoWellnessPhotos.SHOP_IMAGE_COUNT).isEqualTo(33);
        for (int i = 1; i <= 33; i++) {
            var res = new ClassPathResource(DemoWellnessPhotos.classpathAsset(i));
            assertThat(res.exists()).as("asset %02d", i).isTrue();
            byte[] body = res.getInputStream().readAllBytes();
            assertThat(body[0]).isEqualTo((byte) 0xFF);
            assertThat(body[1]).isEqualTo((byte) 0xD8);
            assertThat(body.length).isGreaterThan(1000);
        }
    }

    @Test
    void eachShopIndexMapsToItselfNoCycle() {
        for (int i = 1; i <= 33; i++) {
            assertThat(DemoWellnessPhotos.imageIndexForShop(i)).isEqualTo(i);
        }
    }

    @Test
    void allThirtyThreeFilesAreDistinctBytes() throws Exception {
        Set<Integer> hashes = new HashSet<>();
        for (int i = 1; i <= 33; i++) {
            byte[] body = new ClassPathResource(DemoWellnessPhotos.classpathAsset(i))
                    .getInputStream().readAllBytes();
            hashes.add(java.util.Arrays.hashCode(body));
        }
        assertThat(hashes).hasSize(33);
    }
}
