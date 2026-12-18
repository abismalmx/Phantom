package dev.phantom.app.security;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// Pure-JVM core of the cross-profile intent authentication.
// Signs a canonical payload (action + sorted extras digest + timestamp + nonce)
// with HMAC-SHA256 and verifies it with a bidirectional time window,
// an anti-replay nonce cache and constant-time comparison.
public final class CrossProfileAuthCore {
    public static final long MAX_CLOCK_SKEW_MS = 30_000;
    public static final int KEY_BYTES = 32;
    private static final int DEFAULT_NONCE_CACHE_CAPACITY = 1024;

    private CrossProfileAuthCore() {}

    public static final class NonceCache {
        private final LinkedHashMap<String, Boolean> mMap;

        public NonceCache() {
            this(DEFAULT_NONCE_CACHE_CAPACITY);
        }

        public NonceCache(int capacity) {
            mMap = new LinkedHashMap<String, Boolean>(16, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > capacity;
                }
            };
        }

        public synchronized boolean seen(String nonce) {
            return mMap.containsKey(nonce);
        }

        public synchronized void record(String nonce) {
            mMap.put(nonce, Boolean.TRUE);
        }
    }

    // Length-prefixed encoding so that no combination of keys/values can
    // produce two different payloads with the same byte representation.
    public static String canonicalPayload(String action, SortedMap<String, String> extras,
                                          long timestamp, String nonce) {
        StringBuilder sb = new StringBuilder();
        sb.append("phantom-auth-v1\n");
        appendField(sb, action == null ? "" : action);
        sb.append(extras.size()).append('\n');
        for (Map.Entry<String, String> entry : extras.entrySet()) {
            appendField(sb, entry.getKey());
            appendField(sb, entry.getValue() == null ? "" : entry.getValue());
        }
        sb.append(timestamp).append('\n');
        appendField(sb, nonce == null ? "" : nonce);
        return sb.toString();
    }

    private static void appendField(StringBuilder sb, String value) {
        sb.append(value.length()).append(':').append(value).append('\n');
    }

    public static String sign(String hexKey, String action, SortedMap<String, String> extras,
                              long timestamp, String nonce) {
        byte[] key = decodeKey(hexKey);
        byte[] payload = canonicalPayload(action, extras, timestamp, nonce)
                .getBytes(StandardCharsets.UTF_8);
        return bytesToHex(hmacSha256(key, payload));
    }

    public static boolean verify(String hexKey, String action, SortedMap<String, String> extras,
                                 long timestamp, String nonce, String signatureHex,
                                 long now, NonceCache nonceCache) {
        if (hexKey == null || nonce == null || nonce.isEmpty() || signatureHex == null) {
            return false;
        }
        // Bidirectional window, overflow-safe
        if (timestamp < now - MAX_CLOCK_SKEW_MS || timestamp > now + MAX_CLOCK_SKEW_MS) {
            return false;
        }
        if (nonceCache.seen(nonce)) {
            return false;
        }
        byte[] key;
        byte[] provided;
        try {
            key = decodeKey(hexKey);
        } catch (IllegalArgumentException e) {
            return false;
        }
        provided = hexStringToByteArray(signatureHex);
        if (provided == null || provided.length != KEY_BYTES) {
            return false;
        }
        byte[] payload = canonicalPayload(action, extras, timestamp, nonce)
                .getBytes(StandardCharsets.UTF_8);
        byte[] expected = hmacSha256(key, payload);
        boolean valid = MessageDigest.isEqual(provided, expected);
        if (valid) {
            nonceCache.record(nonce);
        }
        return valid;
    }

    public static byte[] hmacSha256(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    public static byte[] decodeKey(String hexKey) {
        byte[] key = hexKey == null ? null : hexStringToByteArray(hexKey);
        if (key == null || key.length != KEY_BYTES) {
            throw new IllegalArgumentException("Auth key must be 256 bits of hex");
        }
        return key;
    }

    private static final char[] HEX_ARRAY = "0123456789abcdef".toCharArray();

    public static String bytesToHex(byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            chars[i * 2] = HEX_ARRAY[v >>> 4];
            chars[i * 2 + 1] = HEX_ARRAY[v & 0x0F];
        }
        return new String(chars);
    }

    public static byte[] hexStringToByteArray(String s) {
        if (s == null || s.length() % 2 != 0) {
            return null;
        }
        byte[] data = new byte[s.length() / 2];
        for (int i = 0; i < data.length; i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            data[i] = (byte) ((hi << 4) + lo);
        }
        return data;
    }
}
