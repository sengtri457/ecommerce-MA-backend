package com.ma.backend.common.storage;

import com.ma.backend.common.exception.StorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SupabaseStorageServiceTest {

    private MockRestServiceServer server;
    private SupabaseStorageService storageService;
    private SupabaseProperties properties;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();

        properties = new SupabaseProperties();
        properties.setUrl("https://example.supabase.co");
        properties.setServiceRoleKey("test-service-role-key");
        properties.setProductBucket("catalog-media");

        storageService = new SupabaseStorageService(builder.build(), properties);
    }

    @Test
    void uploadShouldSendApiKeyAndAuthorizationBearerHeaders() {
        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile file = new MockMultipartFile("images", "test.png", "image/png", pngHeader);

        server.expect(requestTo(startsWith("https://example.supabase.co/storage/v1/object/catalog-media/products/123/")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("apikey", "test-service-role-key"))
                .andExpect(header("Authorization", "Bearer test-service-role-key"))
                .andRespond(withSuccess());

        StoredObject result = storageService.upload("catalog-media", "products/123", file);

        server.verify();
        assertEquals("catalog-media", result.bucket());
        assertTrue(result.publicUrl().startsWith("https://example.supabase.co/storage/v1/object/public/catalog-media/products/123/"));
    }

    @Test
    void deleteShouldSendApiKeyAndAuthorizationBearerHeaders() {
        server.expect(requestTo("https://example.supabase.co/storage/v1/object/catalog-media/products/123/img.png"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("apikey", "test-service-role-key"))
                .andExpect(header("Authorization", "Bearer test-service-role-key"))
                .andRespond(withSuccess());

        storageService.delete("catalog-media", "products/123/img.png");

        server.verify();
    }

    @Test
    void uploadShouldFailFastWhenServiceRoleKeyMissing() {
        properties.setServiceRoleKey(" ");
        byte[] pngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        MockMultipartFile file = new MockMultipartFile("images", "test.png", "image/png", pngHeader);

        assertThrows(StorageException.class, () ->
                storageService.upload("catalog-media", "products/123", file)
        );
    }
}
