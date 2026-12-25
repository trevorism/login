package com.trevorism.service

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

class ResetCode {

    static final String SEPARATOR = "~"

    private static final int SECRET_BYTES = 32
    private static final SecureRandom secureRandom = new SecureRandom()

    final String id
    final String secret

    private ResetCode(String id, String secret) {
        this.id = id
        this.secret = secret
    }

    static ResetCode parse(String code) {
        int separator = code ? code.indexOf(SEPARATOR) : -1
        if (separator <= 0 || separator == code.length() - SEPARATOR.length()) {
            return null
        }
        String id = code.substring(0, separator)
        return id.isLong() ? new ResetCode(id, code.substring(separator + SEPARATOR.length())) : null
    }

    static String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES]
        secureRandom.nextBytes(bytes)
        return Base64.urlEncoder.withoutPadding().encodeToString(bytes)
    }

    static String hash(String secret) {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8))
        return Base64.urlEncoder.withoutPadding().encodeToString(digest)
    }

    boolean matches(String expectedHash) {
        if (!expectedHash) {
            return false
        }
        return MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.UTF_8), hash(secret).getBytes(StandardCharsets.UTF_8))
    }
}
