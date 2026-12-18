package dev.phantom.app.util;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;

import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import dev.phantom.app.security.CrossProfileAuthCore;
import dev.phantom.app.security.SecureStorageManager;

// Cross-profile intent authentication.
// The shared 256-bit key is generated with a CSPRNG inside the work profile
// (profile owner) and transferred to the main profile exclusively through the
// authenticated IShelterService binder channel (BIND_DEVICE_ADMIN + caller
// package verification). There is no trust-on-first-use path over Intents:
// an unsigned intent can never install a key.
// Every signed intent carries HMAC-SHA256 over a canonical payload
// (action + sorted extras + timestamp + nonce), verified with a bidirectional
// 30s window, an LRU anti-replay nonce cache and constant-time comparison.
public class AuthenticationUtility {
    // Unit separator: cannot appear in package names / action strings,
    // keeps joined string arrays unambiguous in the canonical payload.
    private static final String ARRAY_SEPARATOR = String.valueOf((char) 0x1F);

    private static final CrossProfileAuthCore.NonceCache NONCE_CACHE =
            new CrossProfileAuthCore.NonceCache();

    public static void signIntent(Intent intent) {
        String key = SecureStorageManager.getAuthKey();
        if (key == null) {
            throw new IllegalStateException("Cross-profile auth key has not been established yet");
        }
        long timestamp = System.currentTimeMillis();
        String nonce = UUID.randomUUID().toString();
        intent.putExtra("timestamp", timestamp);
        intent.putExtra("nonce", nonce);
        intent.putExtra("signature", CrossProfileAuthCore.sign(
                key, intent.getAction(), extractExtras(intent), timestamp, nonce));
    }

    public static boolean checkIntent(Intent intent) {
        String key = SecureStorageManager.getAuthKey();
        if (key == null) {
            return false;
        }
        long timestamp = intent.getLongExtra("timestamp", Long.MIN_VALUE);
        String nonce = intent.getStringExtra("nonce");
        String signature = intent.getStringExtra("signature");
        if (nonce == null || signature == null) {
            return false;
        }
        return CrossProfileAuthCore.verify(
                key, intent.getAction(), extractExtras(intent), timestamp, nonce,
                signature, System.currentTimeMillis(), NONCE_CACHE);
    }

    public static void reset() {
        SecureStorageManager.clearAuthKey();
    }

    // Canonical, deterministic view of the intent extras. Only string and
    // primitive values (and string arrays) are authenticated; binder / bundle /
    // parcelable extras are process-local transport objects and are excluded.
    static SortedMap<String, String> extractExtras(Intent intent) {
        SortedMap<String, String> out = new TreeMap<>();
        Bundle extras = intent.getExtras();
        if (extras == null) {
            return out;
        }
        for (String name : extras.keySet()) {
            if ("timestamp".equals(name) || "nonce".equals(name) || "signature".equals(name)
                    || "auth_key".equals(name) || "same_process_token".equals(name)) {
                continue;
            }
            Object value = extras.get(name);
            if (value instanceof String || value instanceof Integer || value instanceof Long
                    || value instanceof Boolean || value instanceof Float || value instanceof Double
                    || value instanceof Short || value instanceof Byte) {
                out.put(name, String.valueOf(value));
            } else if (value instanceof String[]) {
                out.put(name, TextUtils.join(ARRAY_SEPARATOR, (String[]) value));
            } else if (value instanceof boolean[]) {
                out.put(name, "boolean[]:" + java.util.Arrays.toString((boolean[]) value));
            } else if (value instanceof int[]) {
                out.put(name, "int[]:" + java.util.Arrays.toString((int[]) value));
            } else if (value instanceof long[]) {
                out.put(name, "long[]:" + java.util.Arrays.toString((long[]) value));
            } else if (value instanceof double[]) {
                out.put(name, "double[]:" + java.util.Arrays.toString((double[]) value));
            } else if (value instanceof float[]) {
                out.put(name, "float[]:" + java.util.Arrays.toString((float[]) value));
            } else if (value instanceof short[]) {
                out.put(name, "short[]:" + java.util.Arrays.toString((short[]) value));
            } else if (value instanceof byte[]) {
                out.put(name, "byte[]:" + java.util.Arrays.toString((byte[]) value));
            } else if (value instanceof char[]) {
                out.put(name, "char[]:" + java.util.Arrays.toString((char[]) value));
            }
        }
        return out;
    }
}
