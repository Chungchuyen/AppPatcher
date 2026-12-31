package com.apppatcher.module.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AppBackupTest {
    private static Map<String, Map<String, Object>> sample() {
        Map<String, Map<String, Object>> sections = new LinkedHashMap<>();
        sections.put("facebook", Map.of("module.enabled", true, "feed.keywords", "a,b"));
        sections.put("tiktok", Map.of("module_enabled", false, "accent_color", 9133302L,
                "old_video_days", 90));
        sections.put("zalo", Map.of(
                "settings", Map.of("module.enabled", true),
                "notification_rules", Map.of("format_version", 1,
                        "keyword_blocklist", List.of("quảng cáo")),
                "translation", Map.of("endpoint", "https://api.openai.com/v1",
                        "apiKey", "secret-key", "model", "m", "prompt", "p")));
        return sections;
    }

    @Test
    public void plainRoundTripKeepsValuesAndTypes() throws Exception {
        String text = AppBackup.encode(sample(), "1.4.6", 123L, null);
        assertFalse(AppBackup.isEncrypted(text));
        AppBackup.Decoded decoded = AppBackup.decode(text, null);
        assertFalse(decoded.encrypted);
        assertEquals("1.4.6", decoded.appVersion);
        assertEquals(Boolean.TRUE, decoded.sections.get("facebook").get("module.enabled"));
        assertEquals(9133302L,
                ((Number) decoded.sections.get("tiktok").get("accent_color")).longValue());
        @SuppressWarnings("unchecked")
        Map<String, Object> translation =
                (Map<String, Object>) decoded.sections.get("zalo").get("translation");
        assertEquals("secret-key", translation.get("apiKey"));
    }

    @Test
    public void encryptedRoundTripAndWrongPasswordRejected() throws Exception {
        String text = AppBackup.encode(sample(), "1.4.6", 123L, "mat-khau".toCharArray());
        assertTrue(AppBackup.isEncrypted(text));
        assertFalse(text.contains("secret-key"));
        AppBackup.Decoded decoded = AppBackup.decode(text, "mat-khau".toCharArray());
        assertTrue(decoded.encrypted);
        assertThrows(Exception.class,
                () -> AppBackup.decode(text, "sai-mat-khau".toCharArray()));
        assertThrows(Exception.class, () -> AppBackup.decode(text, null));
    }

    @Test
    public void tamperedPlainFileRejectedByChecksum() throws Exception {
        String text = AppBackup.encode(sample(), "1.4.6", 123L, null);
        String tampered = text.replace("\"a,b\"", "\"x,y\"");
        assertThrows(Exception.class, () -> AppBackup.decode(tampered, null));
    }

    @Test
    public void foreignFileRejected() {
        assertThrows(Exception.class, () -> AppBackup.decode("{\"hello\":1}", null));
        assertThrows(Exception.class, () -> AppBackup.decode("", null));
    }
}
