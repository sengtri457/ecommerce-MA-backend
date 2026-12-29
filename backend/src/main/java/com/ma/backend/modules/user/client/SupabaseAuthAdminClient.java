package com.ma.backend.modules.user.client;

import com.ma.backend.common.exception.ApiException;
import com.ma.backend.common.storage.SupabaseProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class SupabaseAuthAdminClient {

    private final RestClient supabaseRestClient;
    private final SupabaseProperties properties;

    /** Deletes the sign-in. A sign-in that is already gone counts as deleted. */
    public void deleteUser(UUID userId) {
        if (!StringUtils.hasText(properties.getUrl()) || !StringUtils.hasText(properties.getServiceRoleKey())) {
            log.error("Supabase URL or service role key is not configured; userId={} was not deleted", userId);
            throw unavailable();
        }
        try {
            supabaseRestClient.delete()
                    .uri(properties.getUrl().replaceAll("/+$", "") + "/auth/v1/admin/users/{id}", userId)
                    .headers(headers -> {
                        headers.set("apikey", properties.getServiceRoleKey());
                        headers.setBearerAuth(properties.getServiceRoleKey());
                    })
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound ex) {
            log.info("Supabase user was already deleted; userId={}", userId);
        } catch (RestClientException ex) {
            log.error("Supabase could not delete userId={}", userId, ex);
            throw unavailable();
        }
    }

    private ApiException unavailable() {
        return new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "ACCOUNT_DELETION_UNAVAILABLE",
                "We could not delete your account right now. Nothing was changed. Please try again later."
        );
    }
}
