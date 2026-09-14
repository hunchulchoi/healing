package com.healingmap.photo;

public interface PhotoStorage {
    String save(long shopId, byte[] data, String extension);
    void delete(String storageKey);
}
