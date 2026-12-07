package dev.sharpy.localaze.server;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The cache entry name for a language under one configuration: the first 16
 * hex characters of SHA-256(baseUrl + "\n" + apiKey), a hyphen, the language.
 * A hash, so the key never appears in a file name.
 *
 * <p>See {@code contract/runtime-contract.md} section 7.
 */
final class CacheKey {

    private CacheKey() {}

    static String namespace(String baseUrl, String apiKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((BaseUrl.trimmed(baseUrl) + "\n" + apiKey).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) hex.append(String.format("%02x", digest[i] & 0xff));
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            // Every JVM is required to provide SHA-256.
            throw new IllegalStateException(impossible);
        }
    }

    static String of(String baseUrl, String apiKey, String language) {
        return namespace(baseUrl, apiKey) + "-" + language;
    }
}
