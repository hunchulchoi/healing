package com.healingmap.photo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;

// dev/테스트용 로컬 저장소. 운영은 S3 어댑터로 교체 (tech-design §2).
@Component
public class LocalPhotoStorage implements PhotoStorage {

    private final Path root;

    public LocalPhotoStorage(@Value("${app.photo-dir:uploads}") String dir) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
    }

    @Override
    public String save(long shopId, byte[] data, String extension) {
        String key = "shops/" + shopId + "/" + java.util.UUID.randomUUID() + "." + extension;
        try {
            Path target = root.resolve(key);
            Files.createDirectories(target.getParent());
            Files.write(target, data);
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String storageKey) {
        try {
            Path target = root.resolve(storageKey).normalize();
            if (!target.startsWith(root)) {
                throw new IllegalArgumentException("storage key escapes root");
            }
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
