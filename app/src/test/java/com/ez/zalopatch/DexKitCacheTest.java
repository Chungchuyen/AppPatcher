package com.ez.zalopatch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Unit test JVM thuan cho DexKitCache (Dot C) — chi test cac ham tinh khong
 * can BuildConfig/Entry: ten method, SHA-256, null-safety. Serialize/parse
 * can BuildConfig.DEXKIT_BUILD nen khong test o day (can chay tren may that
 * hoac them test instrumentation sau).
 */
public class DexKitCacheTest {

    @Test
    public void isMethodNameAcceptsValidJavaIdentifiers() {
        assertTrue(DexKitCache.isMethodName("foo"));
        assertTrue(DexKitCache.isMethodName("a_b$1"));
        assertTrue(DexKitCache.isMethodName("_x"));
    }

    @Test
    public void isMethodNameRejectsInvalid() {
        assertFalse(DexKitCache.isMethodName(null));
        assertFalse(DexKitCache.isMethodName(""));
        assertFalse(DexKitCache.isMethodName("1abc"));
        assertFalse(DexKitCache.isMethodName("a-b"));
        assertFalse(DexKitCache.isMethodName(new String(new char[129]).replace("\0", "a")));
    }

    @Test
    public void isSha256AcceptsOnlyLowercaseHex64() {
        assertTrue(DexKitCache.isSha256("a".repeat(64)));
        assertTrue(DexKitCache.isSha256("0123456789abcdef".repeat(4)));
        assertFalse(DexKitCache.isSha256("a".repeat(63)));
        assertFalse(DexKitCache.isSha256("A".repeat(64)));
        assertFalse(DexKitCache.isSha256(null));
    }

    @Test
    public void nullEntryIsNeverBoundOrResolved() {
        assertFalse(DexKitCache.fullyResolved(null));
        assertFalse(DexKitCache.bindsTo(null, 1L, "a".repeat(64), 0L, 0L, 33, 12, 32));
        assertNull(DexKitCache.restamp(null, 32, 33, 12));
        assertNull(DexKitCache.replaceExtended(null, null));
    }

    @Test
    public void bindsToRejectsInvalidArtifact() {
        // versionCode <= 0 hoac digest rong thi khong bao gio bind.
        assertFalse(DexKitCache.bindsTo(null, 0L, "", 0L, 0L, 33, 12, 32));
    }
}
