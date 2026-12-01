package com.ma.backend.common.storage;

import org.springframework.web.multipart.MultipartFile;

public interface StorageService {

    StoredObject upload(String bucket, String folder, MultipartFile file);

    void delete(String bucket, String objectPath);

    String extractObjectPath(String imageUrl);
}
