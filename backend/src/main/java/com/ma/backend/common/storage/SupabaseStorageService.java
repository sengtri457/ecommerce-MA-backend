package com.ma.backend.common.storage;

import com.ma.backend.common.exception.StorageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupabaseStorageService implements StorageService {

    private final RestClient supabaseRestClient;
    private final SupabaseProperties properties;

    @Override
    public StoredObject upload(String bucket, String folder, MultipartFile file) {
        try {
            // Validate the file before reading its contents
            if (file == null || file.isEmpty()) {
                throw new IllegalArgumentException("Image cannot be empty.");
            }

            if (file.getSize() > properties.getMaxImageSizeBytes()) {
                throw new IllegalArgumentException(
                        "Image size exceeds the maximum allowed size."
                );
            }

            byte[] bytes = file.getBytes();

            // Detect actual image format from its file signature
            String contentType = detectContentType(bytes);
            String extension = getExtension(contentType);

            // Generate a unique filename
            String filename = UUID.randomUUID() + "." + extension;
            String objectPath = folder + "/" + filename;

            // Upload to Supabase Storage
            URI uploadUri = buildObjectUri(bucket, objectPath);

            supabaseRestClient.post()
                    .uri(uploadUri)
                    .headers(this::addAuthenticationHeaders)
                    .header("x-upsert", "false")
                    .contentType(MediaType.parseMediaType(contentType))
                    .body(bytes)
                    .retrieve()
                    .toBodilessEntity();

            // Return storage information to the caller
            String publicUrl = buildPublicUrl(bucket, objectPath);

            return new StoredObject(
                    bucket,
                    objectPath,
                    publicUrl
            );

        } catch (IOException ex) {
            throw new StorageException("Could not read the uploaded image.", ex);
        } catch (RestClientResponseException ex) {
            log.error(
                    "Supabase upload failed. Status: {}, Response: {}",
                    ex.getStatusCode(),
                    ex.getResponseBodyAsString(),
                    ex
            );

            throw new StorageException(
                    "Supabase rejected the image upload. HTTP status: "
                            + ex.getStatusCode().value(),
                    ex
            );
        } catch (RestClientException ex) {
            log.error("Supabase storage connection failed.", ex);
            throw new StorageException(
                    "Could not connect to Supabase Storage.",
                    ex
            );
        }
    }

    @Override
    public void delete(String bucket, String objectPath) {
        try {
            URI deleteUri = buildObjectUri(bucket, objectPath);

            supabaseRestClient.delete()
                    .uri(deleteUri)
                    .headers(this::addAuthenticationHeaders)
                    .retrieve()
                    .toBodilessEntity();

        } catch (RestClientResponseException ex) {
            throw new StorageException(
                    "Could not delete the Supabase object. HTTP status: "
                            + ex.getStatusCode().value(),
                    ex
            );
        } catch (RestClientException ex) {
            throw new StorageException(
                    "Could not connect to Supabase Storage.",
                    ex
            );
        }
    }
    @Override
    public String extractObjectPath(String imageUrl) {
        String marker = "/storage/v1/object/public/"
                + properties.getProductBucket() + "/";

        int index = imageUrl.indexOf(marker);

        if (index == -1) {
            throw new StorageException("Invalid Supabase image URL.", null);
        }

        return imageUrl.substring(index + marker.length());
    }

    private void addAuthenticationHeaders(HttpHeaders headers) {
        if (!StringUtils.hasText(properties.getServiceRoleKey())) {
            throw new StorageException("Supabase service role key is not configured.", null);
        }
        headers.set("apikey", properties.getServiceRoleKey());
        headers.setBearerAuth(properties.getServiceRoleKey());
    }

    private URI buildObjectUri(String bucket, String objectPath) {
        return UriComponentsBuilder
                .fromUriString(properties.getUrl())
                .pathSegment("storage", "v1", "object", bucket)
                .path("/" + objectPath)
                .build()
                .encode()
                .toUri();
    }

    private String buildPublicUrl(String bucket, String objectPath) {
        return properties.getUrl().replaceAll("/+$", "")
                + "/storage/v1/object/public/"
                + bucket
                + "/"
                + objectPath;
    }

    private String detectContentType(byte[] bytes) {

        // JPEG
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }

        // PNG
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "image/png";
        }

        // WebP
        if (bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return "image/webp";
        }

        throw new IllegalArgumentException(
                "Only JPEG, PNG, and WebP images are allowed."
        );
    }

    private String getExtension(String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> throw new IllegalArgumentException(
                    "Unsupported image type."
            );
        };
    }
}
