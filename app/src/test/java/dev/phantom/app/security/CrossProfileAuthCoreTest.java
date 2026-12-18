package dev.phantom.app.security;

import org.junit.Test;

import java.util.SortedMap;
import java.util.TreeMap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class CrossProfileAuthCoreTest {
    private static final String KEY = repeat("ab", 32);
    private static final String OTHER_KEY = repeat("cd", 32);
    private static final long NOW = 1_700_000_000_000L;

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    private static SortedMap<String, String> extras() {
        SortedMap<String, String> map = new TreeMap<>();
        map.put("packageName", "com.example.app");
        map.put("shouldFreeze", "true");
        return map;
    }

    private static String sign(SortedMap<String, String> extras, long ts, String nonce) {
        return CrossProfileAuthCore.sign(KEY, "dev.phantom.app.action.UNFREEZE_AND_LAUNCH", extras, ts, nonce);
    }

    private static boolean verify(SortedMap<String, String> extras, long ts, String nonce,
                                  String signature, CrossProfileAuthCore.NonceCache cache) {
        return CrossProfileAuthCore.verify(KEY, "dev.phantom.app.action.UNFREEZE_AND_LAUNCH",
                extras, ts, nonce, signature, NOW, cache);
    }

    @Test
    public void validSignatureVerifies() {
        String sig = sign(extras(), NOW, "nonce-1");
        assertTrue(verify(extras(), NOW, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void tamperedActionFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        assertFalse(CrossProfileAuthCore.verify(KEY, "dev.phantom.app.action.FREEZE_ALL_IN_LIST",
                extras(), NOW, "nonce-1", sig, NOW, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void tamperedExtraFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        SortedMap<String, String> tampered = extras();
        tampered.put("packageName", "com.evil.app");
        assertFalse(verify(tampered, NOW, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void addedExtraFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        SortedMap<String, String> tampered = extras();
        tampered.put("list", "com.evil.app");
        assertFalse(verify(tampered, NOW, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void removedExtraFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        SortedMap<String, String> tampered = extras();
        tampered.remove("shouldFreeze");
        assertFalse(verify(tampered, NOW, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void tamperedTimestampFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        assertFalse(verify(extras(), NOW + 1000, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void tamperedNonceFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        assertFalse(verify(extras(), NOW, "nonce-2", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void tamperedSignatureFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        char first = sig.charAt(0);
        String flipped = (first == 'a' ? 'b' : 'a') + sig.substring(1);
        assertFalse(verify(extras(), NOW, "nonce-1", flipped, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void replayedNonceFails() {
        CrossProfileAuthCore.NonceCache cache = new CrossProfileAuthCore.NonceCache();
        String sig = sign(extras(), NOW, "nonce-1");
        assertTrue(verify(extras(), NOW, "nonce-1", sig, cache));
        assertFalse(verify(extras(), NOW, "nonce-1", sig, cache));
    }

    @Test
    public void futureTimestampBeyondSkewFails() {
        long future = NOW + CrossProfileAuthCore.MAX_CLOCK_SKEW_MS + 1;
        String sig = sign(extras(), future, "nonce-1");
        assertFalse(verify(extras(), future, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void expiredTimestampFails() {
        long past = NOW - CrossProfileAuthCore.MAX_CLOCK_SKEW_MS - 1;
        String sig = sign(extras(), past, "nonce-1");
        assertFalse(verify(extras(), past, "nonce-1", sig, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void boundaryTimestampsAccepted() {
        CrossProfileAuthCore.NonceCache cache = new CrossProfileAuthCore.NonceCache();
        long future = NOW + CrossProfileAuthCore.MAX_CLOCK_SKEW_MS;
        long past = NOW - CrossProfileAuthCore.MAX_CLOCK_SKEW_MS;
        assertTrue(verify(extras(), future, "n-f", sign(extras(), future, "n-f"), cache));
        assertTrue(verify(extras(), past, "n-p", sign(extras(), past, "n-p"), cache));
    }

    @Test
    public void extremeTimestampDoesNotOverflow() {
        assertFalse(verify(extras(), Long.MIN_VALUE, "nonce-1",
                sign(extras(), Long.MIN_VALUE, "nonce-1"), new CrossProfileAuthCore.NonceCache()));
        assertFalse(verify(extras(), Long.MAX_VALUE, "nonce-2",
                sign(extras(), Long.MAX_VALUE, "nonce-2"), new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void wrongKeyFails() {
        String sig = sign(extras(), NOW, "nonce-1");
        assertFalse(CrossProfileAuthCore.verify(OTHER_KEY, "dev.phantom.app.action.UNFREEZE_AND_LAUNCH",
                extras(), NOW, "nonce-1", sig, NOW, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void missingFieldsFail() {
        String sig = sign(extras(), NOW, "nonce-1");
        CrossProfileAuthCore.NonceCache cache = new CrossProfileAuthCore.NonceCache();
        assertFalse(verify(extras(), NOW, null, sig, cache));
        assertFalse(verify(extras(), NOW, "", sig, cache));
        assertFalse(verify(extras(), NOW, "nonce-1", null, cache));
        assertFalse(CrossProfileAuthCore.verify(null, "a", extras(), NOW, "n", sig, NOW, cache));
    }

    @Test
    public void malformedSignatureFails() {
        CrossProfileAuthCore.NonceCache cache = new CrossProfileAuthCore.NonceCache();
        assertFalse(verify(extras(), NOW, "nonce-1", "xyz", cache));
        assertFalse(verify(extras(), NOW, "nonce-1", repeat("ab", 31), cache));
        assertFalse(verify(extras(), NOW, "nonce-1", repeat("zz", 32), cache));
    }

    @Test
    public void malformedKeyFails() {
        assertFalse(CrossProfileAuthCore.verify("short", "a", extras(), NOW, "n",
                sign(extras(), NOW, "n"), NOW, new CrossProfileAuthCore.NonceCache()));
    }

    @Test
    public void nonceCacheEvictsOldest() {
        CrossProfileAuthCore.NonceCache cache = new CrossProfileAuthCore.NonceCache(2);
        cache.record("n1");
        cache.record("n2");
        cache.record("n3");
        assertFalse(cache.seen("n1"));
        assertTrue(cache.seen("n2"));
        assertTrue(cache.seen("n3"));
    }

    @Test
    public void canonicalPayloadIsOrderIndependentAndUnambiguous() {
        SortedMap<String, String> a = new TreeMap<>();
        a.put("x", "1");
        a.put("y", "2");
        SortedMap<String, String> b = new TreeMap<>();
        b.put("y", "2");
        b.put("x", "1");
        assertEquals(CrossProfileAuthCore.canonicalPayload("act", a, NOW, "n"),
                CrossProfileAuthCore.canonicalPayload("act", b, NOW, "n"));

        // Length-prefixing prevents boundary collisions between key/value pairs
        SortedMap<String, String> c = new TreeMap<>();
        c.put("ab", "c");
        SortedMap<String, String> d = new TreeMap<>();
        d.put("a", "bc");
        assertNotEquals(CrossProfileAuthCore.canonicalPayload("act", c, NOW, "n"),
                CrossProfileAuthCore.canonicalPayload("act", d, NOW, "n"));
    }

    @Test
    public void hexRoundTrip() {
        byte[] bytes = new byte[32];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;
        assertArrayEquals(bytes, CrossProfileAuthCore.hexStringToByteArray(
                CrossProfileAuthCore.bytesToHex(bytes)));
    }
}
