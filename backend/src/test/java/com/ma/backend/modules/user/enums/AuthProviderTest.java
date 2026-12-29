package com.ma.backend.modules.user.enums;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuthProviderTest {

    @Test
    void fromSupabaseClaimMapsKnownAndUnknownProvidersSafely() {
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim(null));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim("   "));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim("email"));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim(" EMAIL "));
        assertEquals(AuthProvider.GOOGLE, AuthProvider.fromSupabaseClaim("google"));
        assertEquals(AuthProvider.GOOGLE, AuthProvider.fromSupabaseClaim(" Google "));
        assertEquals(AuthProvider.OTHER, AuthProvider.fromSupabaseClaim("apple"));
        assertEquals(AuthProvider.OTHER, AuthProvider.fromSupabaseClaim("facebook"));
    }

    @Test
    void normalizeLinkedProvidersDeduplicatesSortsAndIncludesPrimary() {
        assertEquals(
                "GOOGLE",
                AuthProvider.normalizeLinkedProviders(AuthProvider.GOOGLE, List.of("google"))
        );
        assertEquals(
                "EMAIL,GOOGLE",
                AuthProvider.normalizeLinkedProviders(
                        AuthProvider.EMAIL,
                        Arrays.asList("google", "email", "GOOGLE", null, " ")
                )
        );
        assertEquals(
                "EMAIL,GOOGLE,OTHER",
                AuthProvider.normalizeLinkedProviders(
                        AuthProvider.GOOGLE,
                        List.of("apple", "email")
                )
        );
        assertEquals(
                "EMAIL",
                AuthProvider.normalizeLinkedProviders(null, null)
        );
    }

    @Test
    void parseLinkedProvidersReturnsSortedCanonicalListWithFallback() {
        assertEquals(
                List.of("EMAIL", "GOOGLE"),
                AuthProvider.parseLinkedProviders("GOOGLE, email , google", AuthProvider.EMAIL)
        );
        assertEquals(
                List.of("GOOGLE"),
                AuthProvider.parseLinkedProviders(null, AuthProvider.GOOGLE)
        );
        assertEquals(
                List.of("EMAIL"),
                AuthProvider.parseLinkedProviders("   ", null)
        );
    }
}
