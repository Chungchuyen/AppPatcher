package tn.loukious.facebookappadsremover.core;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ma hoa file xuat phien Facebook bang mat khau nguoi dung dat.
 *
 * Thuan Java (javax.crypto + java.util.Base64, minSdk 29) de dung chung
 * o tien trinh module (nhan dien file) va tien trinh Facebook (ma hoa /
 * giai ma tren thread nen cua SessionBackup), va unit test tren JVM
 * khong can Android.
 *
 * Dinh dang file (JSON, format 3): header ro rang gom magic + version +
 * tham so PBKDF2 + salt/IV ngau nhien, payload la ciphertext AES-256-GCM
 * (kem tag xac thuc) ma hoa toan bo JSON phien cu (format 2) o ben trong.
 * Header duoc gan lam AAD cua GCM: sua bat ky truong header nao cung lam
 * giai ma that bai. Mat khau khong duoc luu o dau; quen mat khau thi
 * khong khoi phuc duoc file.
 */
public final class SessionCrypto {

    public static final String MAGIC = "APFB-SESSION-ENC";
    public static final int VERSION = 1;
    /** So vong PBKDF2 khi xuat moi; vua du cham de chong do mat khau,
     *  vua khong lam dien thoai dung lau (chay tren thread nen). */
    public static final int ITERATIONS = 210_000;
    /** Gioi han chap nhan khi doc file: chan file gia mao dat iterations
     *  khong lo lam treo may, va chan ha cap xuong qua thap. */
    static final int MIN_ITERATIONS = 10_000;
    static final int MAX_ITERATIONS = 1_000_000;
    public static final int MIN_PASSWORD_LENGTH = 6;

    private static final String KDF = "PBKDF2WithHmacSHA256";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private SessionCrypto() {
    }

    /** Cac truong cua envelope da ma hoa (salt/iv/ciphertext dang byte tho). */
    public static final class Encrypted {
        public final int iterations;
        public final byte[] salt;
        public final byte[] iv;
        public final byte[] ciphertext;

        Encrypted(int iterations, byte[] salt, byte[] iv, byte[] ciphertext) {
            this.iterations = iterations;
            this.salt = salt;
            this.iv = iv;
            this.ciphertext = ciphertext;
        }
    }

    public static Encrypted encrypt(char[] password, byte[] plaintext)
            throws GeneralSecurityException {
        return encrypt(password, plaintext, ITERATIONS);
    }

    static Encrypted encrypt(char[] password, byte[] plaintext, int iterations)
            throws GeneralSecurityException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(salt);
        random.nextBytes(iv);
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations),
                new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(aad(iterations, salt, iv));
        return new Encrypted(iterations, salt, iv, cipher.doFinal(plaintext));
    }

    /**
     * Giai ma; sai mat khau hoac file bi sua nem AEADBadTagException
     * (lop con cua GeneralSecurityException) de ben goi bao loi ro rang.
     */
    public static byte[] decrypt(char[] password, Encrypted encrypted)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(CIPHER);
        cipher.init(Cipher.DECRYPT_MODE,
                deriveKey(password, encrypted.salt, encrypted.iterations),
                new GCMParameterSpec(TAG_BITS, encrypted.iv));
        cipher.updateAAD(aad(encrypted.iterations, encrypted.salt, encrypted.iv));
        return cipher.doFinal(encrypted.ciphertext);
    }

    private static SecretKeySpec deriveKey(char[] password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            byte[] key = SecretKeyFactory.getInstance(KDF).generateSecret(spec).getEncoded();
            try {
                return new SecretKeySpec(key, "AES");
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } finally {
            spec.clearPassword();
        }
    }

    /** Header gan vao tag GCM: doi iterations/salt/iv la giai ma hong. */
    private static byte[] aad(int iterations, byte[] salt, byte[] iv) {
        String header = MAGIC + "|" + VERSION + "|" + KDF + "|" + iterations + "|"
                + Base64.getEncoder().encodeToString(salt) + "|"
                + Base64.getEncoder().encodeToString(iv) + "|" + CIPHER;
        return header.getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------
    // Envelope JSON (format 3). Moi gia tri ghi ra deu la hang so, so
    // nguyen hoac Base64 nen ghep chuoi truc tiep la an toan, khong can
    // org.json (giu lop nay thuan JVM cho unit test).
    // ------------------------------------------------------------------

    public static String toEnvelopeJson(Encrypted encrypted, long exportedAtMillis) {
        Base64.Encoder b64 = Base64.getEncoder();
        return "{\n"
                + "  \"format\": 3,\n"
                + "  \"encrypted\": true,\n"
                + "  \"magic\": \"" + MAGIC + "\",\n"
                + "  \"version\": " + VERSION + ",\n"
                + "  \"kdf\": \"" + KDF + "\",\n"
                + "  \"iterations\": " + encrypted.iterations + ",\n"
                + "  \"salt\": \"" + b64.encodeToString(encrypted.salt) + "\",\n"
                + "  \"cipher\": \"" + CIPHER + "\",\n"
                + "  \"iv\": \"" + b64.encodeToString(encrypted.iv) + "\",\n"
                + "  \"exported_at\": " + exportedAtMillis + ",\n"
                + "  \"data\": \"" + b64.encodeToString(encrypted.ciphertext) + "\"\n"
                + "}\n";
    }

    private static final Pattern MAGIC_PATTERN = Pattern.compile(
            "\"magic\"\\s*:\\s*\"" + Pattern.quote(MAGIC) + "\"");

    /**
     * Nhan dien nhanh phia giao dien (file nguoi dung chon) de biet co can
     * hoi mat khau khong. Ben giai ma van kiem tra day du bang
     * {@link #parseEnvelope(String)} nen nhan dien nhanh sai khong gay
     * rui ro bao mat.
     */
    public static boolean looksEncrypted(String text) {
        return text != null && MAGIC_PATTERN.matcher(text).find();
    }

    /**
     * Doc va kiem tra chat envelope; tra null neu khong dung dinh dang
     * (sai magic/version/kdf/cipher, iterations ngoai gioi han, salt/iv
     * sai do dai, Base64 hong). Khong nem ngoai le.
     */
    public static Encrypted parseEnvelope(String text) {
        if (text == null || !looksEncrypted(text)) return null;
        try {
            if (!Integer.toString(VERSION).equals(numberField(text, "version"))) return null;
            if (!KDF.equals(stringField(text, "kdf"))) return null;
            if (!CIPHER.equals(stringField(text, "cipher"))) return null;
            String iterationsText = numberField(text, "iterations");
            if (iterationsText == null) return null;
            int iterations = Integer.parseInt(iterationsText);
            if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) return null;
            byte[] salt = decodeField(text, "salt");
            byte[] iv = decodeField(text, "iv");
            byte[] data = decodeField(text, "data");
            if (salt == null || salt.length < SALT_BYTES || salt.length > 32) return null;
            if (iv == null || iv.length != IV_BYTES) return null;
            // Ciphertext phai chua it nhat tag GCM 16 byte + 1 byte du lieu.
            if (data == null || data.length <= TAG_BITS / 8) return null;
            return new Encrypted(iterations, salt, iv, data);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String stringField(String text, String name) {
        Matcher m = Pattern.compile(
                "\"" + name + "\"\\s*:\\s*\"([A-Za-z0-9+/=._-]+)\"").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static String numberField(String text, String name) {
        Matcher m = Pattern.compile(
                "\"" + name + "\"\\s*:\\s*([0-9]{1,10})").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static byte[] decodeField(String text, String name) {
        String value = stringField(text, name);
        if (value == null) return null;
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
