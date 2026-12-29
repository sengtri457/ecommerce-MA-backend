package com.ma.backend.modules.user.enums;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public enum AuthProvider {
    EMAIL,
    GOOGLE,
    OTHER;

    public static AuthProvider fromSupabaseClaim(String rawProvider) {
        if (rawProvider == null || rawProvider.isBlank()) {
            return EMAIL;
        }
        return switch (rawProvider.trim().toLowerCase(Locale.ROOT)) {
            case "email" -> EMAIL;
            case "google" -> GOOGLE;
            default -> OTHER;
        };
    }

    public static String normalizeLinkedProviders(AuthProvider primary, Collection<?> rawProviders) {
        Set<String> normalized = new TreeSet<>();
        AuthProvider effectivePrimary = primary != null ? primary : EMAIL;
        normalized.add(effectivePrimary.name());

        if (rawProviders != null) {
            for (Object entry : rawProviders) {
                if (entry instanceof String value && !value.isBlank()) {
                    normalized.add(fromSupabaseClaim(value).name());
                }
            }
        }
        return String.join(",", normalized);
    }

    public static List<String> parseLinkedProviders(String storedProviders, AuthProvider fallback) {
        Set<String> parsed = new TreeSet<>();
        if (storedProviders != null && !storedProviders.isBlank()) {
            for (String token : storedProviders.split(",")) {
                if (!token.isBlank()) {
                    parsed.add(fromSupabaseClaim(token).name());
                }
            }
        }
        if (parsed.isEmpty()) {
            parsed.add((fallback != null ? fallback : EMAIL).name());
        }
        return List.copyOf(parsed);
    }
}
