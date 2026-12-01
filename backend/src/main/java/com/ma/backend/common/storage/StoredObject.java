package com.ma.backend.common.storage;

public record StoredObject(
        String bucket,
        String path,
        String publicUrl
) {
}
