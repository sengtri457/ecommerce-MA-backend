package com.ma.backend.modules.user.client;

import com.ma.backend.common.exception.ApiException;
import com.ma.backend.common.storage.SupabaseProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SupabaseAuthAdminClientTest {

    @Test
    void deletesTheSignInAndReportsFailures() {
        UUID userId = UUID.randomUUID();
        SupabaseProperties properties = new SupabaseProperties();
        properties.setUrl("https://project.supabase.test/");
        properties.setServiceRoleKey("test-key");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        SupabaseAuthAdminClient client = new SupabaseAuthAdminClient(builder.build(), properties);

        String url = "https://project.supabase.test/auth/v1/admin/users/" + userId;
        server.expect(requestTo(url))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("apikey", "test-key"))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andRespond(withSuccess());
        server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(url)).andRespond(withServerError());

        assertDoesNotThrow(() -> client.deleteUser(userId));
        assertDoesNotThrow(() -> client.deleteUser(userId));
        ApiException failure = assertThrows(ApiException.class, () -> client.deleteUser(userId));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failure.getHttpStatus());
        server.verify();

        properties.setServiceRoleKey("");
        assertThrows(ApiException.class, () -> client.deleteUser(userId));
    }
}
