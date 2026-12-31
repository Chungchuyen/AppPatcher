package com.apppatcher.module.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PrefsXmlTest {
    // XML như file tiktokpatchxposed.xml thật, gồm khóa lạ ngoài danh sách
    // trắng sao lưu (android_id, playback_speed...) phải giữ nguyên khi merge.
    private static final String REAL_XML =
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n"
                    + "<map>\n"
                    + "    <boolean name=\"module_enabled\" value=\"true\" />\n"
                    + "    <boolean name=\"ghost_stories\" value=\"false\" />\n"
                    + "    <string name=\"double_tap_action\">like</string>\n"
                    + "    <string name=\"region\"></string>\n"
                    + "    <string name=\"android_id\">a1b2c3 &amp; lạ</string>\n"
                    + "    <int name=\"old_video_days\" value=\"90\" />\n"
                    + "    <long name=\"overlay_opacity\" value=\"100\" />\n"
                    + "    <long name=\"accent_color\" value=\"9133302\" />\n"
                    + "    <float name=\"playback_speed\" value=\"1.5\" />\n"
                    + "    <set name=\"font\">\n"
                    + "        <string>Roboto</string>\n"
                    + "        <string>Noto &lt;Sans&gt;</string>\n"
                    + "    </set>\n"
                    + "</map>\n";

    @Test
    public void parseRealTikTokXmlKeepsTypesAndUnknownKeys() throws Exception {
        Map<String, Object> parsed = PrefsXml.parse(REAL_XML);
        assertEquals(Boolean.TRUE, parsed.get("module_enabled"));
        assertEquals(Boolean.FALSE, parsed.get("ghost_stories"));
        assertEquals("like", parsed.get("double_tap_action"));
        assertEquals("", parsed.get("region"));
        assertEquals("a1b2c3 & lạ", parsed.get("android_id"));
        assertEquals(90, parsed.get("old_video_days"));
        assertEquals(100L, parsed.get("overlay_opacity"));
        assertEquals(9133302L, parsed.get("accent_color"));
        assertEquals(1.5f, parsed.get("playback_speed"));
        assertEquals(List.of("Roboto", "Noto <Sans>"), parsed.get("font"));
    }

    @Test
    public void serializeThenParseRoundTrip() throws Exception {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("module_enabled", true);
        values.put("double_tap_action", "comments");
        values.put("old_video_days", 30);
        values.put("overlay_opacity", 80L);
        values.put("playback_speed", 2.0f);
        values.put("font", List.of("A & B", "C <D>"));
        values.put("android_id", "giữ khóa lạ \"ngoặc\"");
        Map<String, Object> back = PrefsXml.parse(PrefsXml.serialize(values));
        assertEquals(values, back);
    }

    @Test
    public void emptyMapSerializesToParseableXml() throws Exception {
        // Quay lui khi trước khôi phục chưa có file: ghi XML trống tại chỗ,
        // tuyệt đối không xoá file cấu hình TikTok.
        String xml = PrefsXml.serialize(Map.of());
        assertTrue(xml.contains("<map>"));
        assertTrue(PrefsXml.parse(xml).isEmpty());
    }

    @Test
    public void doctypeRejectedBeforeParse() {
        String xxe = "<?xml version='1.0'?>\n"
                + "<!DOCTYPE map [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>\n"
                + "<map><string name=\"a\">&xxe;</string></map>";
        assertThrows(Exception.class, () -> PrefsXml.parse(xxe));
    }
}
