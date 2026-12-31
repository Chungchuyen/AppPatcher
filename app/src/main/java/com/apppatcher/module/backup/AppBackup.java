package com.apppatcher.module.backup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Định dạng sao lưu toàn bộ cấu hình AppPatcher (v1.4.6).
 *
 * <p>Nguyên tắc chống lỗi mất cấu hình như bên OnePlus Ace3V: file phải đủ
 * mọi section, checksum khớp và mọi key/kiểu được kiểm tra xong trước khi
 * bất kỳ section nào bị ghi. Codec này không biết key nào hợp lệ — danh sách
 * trắng nằm ở tầng gọi — nhưng nó bảo đảm cấu trúc, phiên bản và toàn vẹn.
 *
 * <p>Hai dạng file: JSON thường (không chứa khóa dịch) và JSON mã hoá
 * PBKDF2 + AES-GCM (được chứa khóa dịch). Quên mật khẩu là không mở được.
 */
public final class AppBackup {
    public static final int FORMAT_VERSION = 1;
    private static final String MAGIC = "apppatcher-backup";
    private static final int PBKDF2_ITERATIONS = 210_000;
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private AppBackup() {}

    public static final class Decoded {
        public final Map<String, Map<String, Object>> sections;
        public final boolean encrypted;
        public final String appVersion;
        public final long exportedAt;

        Decoded(Map<String, Map<String, Object>> sections, boolean encrypted,
                String appVersion, long exportedAt) {
            this.sections = sections;
            this.encrypted = encrypted;
            this.appVersion = appVersion;
            this.exportedAt = exportedAt;
        }
    }

    public static boolean isEncrypted(String text) {
        try {
            JSONObject root = new JSONObject(text);
            return MAGIC.equals(root.optString("magic")) && root.optBoolean("encrypted", false);
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Mã hoá khi password khác null/rỗng; ngược lại xuất JSON thường. */
    public static String encode(Map<String, Map<String, Object>> sections,
                                String appVersion, long exportedAt,
                                char[] password) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("magic", MAGIC);
        payload.put("format_version", FORMAT_VERSION);
        payload.put("app_version", appVersion == null ? "" : appVersion);
        payload.put("exported_at", exportedAt);
        JSONObject secs = new JSONObject();
        for (Map.Entry<String, Map<String, Object>> e : new TreeMap<>(sections).entrySet()) {
            secs.put(e.getKey(), valueToJson(e.getValue()));
        }
        payload.put("sections", secs);
        String payloadText = payload.toString();
        String checksum = sha256(payloadText);

        JSONObject root = new JSONObject();
        root.put("magic", MAGIC);
        root.put("format_version", FORMAT_VERSION);
        if (password == null || password.length == 0) {
            root.put("encrypted", false);
            root.put("checksum", checksum);
            // Payload lưu dạng chuỗi nguyên văn: JSONObject không bảo đảm
            // thứ tự khóa khi serialize lại, checksum sẽ lệch nếu lưu object.
            root.put("payload", payloadText);
            return root.toString(2);
        }
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[16];
        byte[] iv = new byte[12];
        random.nextBytes(salt);
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt),
                new GCMParameterSpec(128, iv));
        byte[] cipherText = cipher.doFinal(payloadText.getBytes(StandardCharsets.UTF_8));
        root.put("encrypted", true);
        root.put("kdf", "PBKDF2WithHmacSHA256");
        root.put("iterations", PBKDF2_ITERATIONS);
        root.put("salt", Base64.getEncoder().encodeToString(salt));
        root.put("iv", Base64.getEncoder().encodeToString(iv));
        root.put("checksum", checksum);
        root.put("payload", Base64.getEncoder().encodeToString(cipherText));
        return root.toString(2);
    }

    public static Decoded decode(String text, char[] password) throws Exception {
        if (text == null || text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("File sao lưu trống hoặc quá lớn");
        }
        JSONObject root = new JSONObject(text);
        if (!MAGIC.equals(root.optString("magic"))) {
            throw new IllegalArgumentException("Không phải file sao lưu AppPatcher");
        }
        if (root.optInt("format_version", -1) != FORMAT_VERSION) {
            throw new IllegalArgumentException("Phiên bản định dạng sao lưu không được hỗ trợ");
        }
        boolean encrypted = root.optBoolean("encrypted", false);
        String expectedChecksum = root.optString("checksum", "");
        JSONObject payload;
        if (encrypted) {
            if (password == null || password.length == 0) {
                throw new IllegalArgumentException("File đã mã hoá, cần mật khẩu");
            }
            int iterations = root.optInt("iterations", 0);
            if (iterations < 50_000 || iterations > 2_000_000) {
                throw new IllegalArgumentException("Thông số mã hoá không hợp lệ");
            }
            byte[] salt = Base64.getDecoder().decode(root.getString("salt"));
            byte[] iv = Base64.getDecoder().decode(root.getString("iv"));
            byte[] cipherText = Base64.getDecoder().decode(root.getString("payload"));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations),
                    new GCMParameterSpec(128, iv));
            String payloadText;
            try {
                payloadText = new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new IllegalArgumentException("Sai mật khẩu hoặc file đã hỏng");
            }
            if (!sha256(payloadText).equals(expectedChecksum)) {
                throw new IllegalArgumentException("Checksum không khớp, file đã hỏng");
            }
            payload = new JSONObject(payloadText);
        } else {
            String payloadText = root.optString("payload", "");
            if (payloadText.isEmpty()) {
                throw new IllegalArgumentException("Thiếu dữ liệu sao lưu");
            }
            if (!sha256(payloadText).equals(expectedChecksum)) {
                throw new IllegalArgumentException("Checksum không khớp, file đã hỏng");
            }
            payload = new JSONObject(payloadText);
        }
        if (!MAGIC.equals(payload.optString("magic"))
                || payload.optInt("format_version", -1) != FORMAT_VERSION) {
            throw new IllegalArgumentException("Dữ liệu sao lưu không hợp lệ");
        }
        JSONObject secs = payload.optJSONObject("sections");
        if (secs == null) throw new IllegalArgumentException("Thiếu các mục cấu hình");
        Map<String, Map<String, Object>> sections = new LinkedHashMap<>();
        Iterator<String> names = secs.keys();
        while (names.hasNext()) {
            String name = names.next();
            JSONObject sec = secs.optJSONObject(name);
            if (sec == null) throw new IllegalArgumentException("Mục " + name + " không hợp lệ");
            sections.put(name, jsonToMap(sec));
        }
        return new Decoded(sections, encrypted,
                payload.optString("app_version", ""), payload.optLong("exported_at", 0));
    }

    private static SecretKeySpec key(char[] password, byte[] salt) throws Exception {
        return key(password, salt, PBKDF2_ITERATIONS);
    }

    private static SecretKeySpec key(char[] password, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            return new SecretKeySpec(raw, "AES");
        } finally {
            spec.clearPassword();
        }
    }

    static String sha256(String text) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte b : digest) out.append(String.format("%02x", b));
        return out.toString();
    }

    private static Object valueToJson(Object value) throws Exception {
        if (value == null || value instanceof Boolean || value instanceof String
                || value instanceof Integer || value instanceof Long
                || value instanceof Double || value instanceof Float) {
            return value;
        }
        if (value instanceof Map<?, ?> map) {
            JSONObject out = new JSONObject();
            Map<String, Object> sorted = new TreeMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                sorted.put(String.valueOf(e.getKey()), e.getValue());
            }
            for (Map.Entry<String, Object> e : sorted.entrySet()) {
                out.put(e.getKey(), valueToJson(e.getValue()));
            }
            return out;
        }
        if (value instanceof List<?> list) {
            JSONArray out = new JSONArray();
            for (Object item : list) out.put(valueToJson(item));
            return out;
        }
        throw new IllegalArgumentException("Kiểu giá trị không sao lưu được: "
                + value.getClass().getSimpleName());
    }

    private static Map<String, Object> jsonToMap(JSONObject json) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        Iterator<String> keys = json.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            out.put(key, jsonToValue(json.get(key)));
        }
        return out;
    }

    private static Object jsonToValue(Object value) throws Exception {
        if (value == JSONObject.NULL) return null;
        if (value instanceof JSONObject obj) return jsonToMap(obj);
        if (value instanceof JSONArray arr) {
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) out.add(jsonToValue(arr.get(i)));
            return out;
        }
        return value;
    }
}
