package tn.loukious.facebookappadsremover.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.charset.StandardCharsets;

import javax.crypto.AEADBadTagException;

import org.junit.Test;

/**
 * Unit test JVM thuan cho ma hoa file xuat phien Facebook: SessionCrypto
 * khong dung Android API nao nen chay thang tren may tinh. Iterations
 * ha xuong muc toi thieu duoc chap nhan de test nhanh; ban xuat that
 * dung SessionCrypto.ITERATIONS.
 */
public class SessionCryptoTest {

    private static final int TEST_ITERATIONS = SessionCrypto.MIN_ITERATIONS;
    private static final byte[] PLAINTEXT =
            "{\"format\":2,\"files\":{\"authentication\":\"dGVzdA==\"}}"
                    .getBytes(StandardCharsets.UTF_8);

    @Test
    public void encryptEnvelopeParseDecryptRoundTrip() throws Exception {
        SessionCrypto.Encrypted encrypted =
                SessionCrypto.encrypt("mat-khau-123".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        String envelope = SessionCrypto.toEnvelopeJson(encrypted, 1_700_000_000_000L);

        assertTrue(SessionCrypto.looksEncrypted(envelope));
        // Plaintext (ke ca noi dung file phien dang Base64) khong lo trong envelope.
        assertFalse(envelope.contains("authentication"));
        assertFalse(envelope.contains("dGVzdA=="));

        SessionCrypto.Encrypted parsed = SessionCrypto.parseEnvelope(envelope);
        assertNotNull(parsed);
        assertEquals(TEST_ITERATIONS, parsed.iterations);
        assertArrayEquals(PLAINTEXT,
                SessionCrypto.decrypt("mat-khau-123".toCharArray(), parsed));
    }

    @Test
    public void wrongPasswordFailsWithBadTag() throws Exception {
        SessionCrypto.Encrypted encrypted =
                SessionCrypto.encrypt("dung-mat-khau".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        try {
            SessionCrypto.decrypt("sai-mat-khau".toCharArray(), encrypted);
            fail("Sai mat khau phai nem AEADBadTagException");
        } catch (AEADBadTagException expected) {
            // Ben goi (SessionBackup) bat rieng loi nay de bao sai mat khau.
        }
    }

    @Test
    public void tamperedHeaderFailsDecrypt() throws Exception {
        SessionCrypto.Encrypted encrypted =
                SessionCrypto.encrypt("mat-khau-123".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        String envelope = SessionCrypto.toEnvelopeJson(encrypted, 0L)
                .replace("\"iterations\": " + TEST_ITERATIONS,
                        "\"iterations\": " + (TEST_ITERATIONS + 1));
        SessionCrypto.Encrypted parsed = SessionCrypto.parseEnvelope(envelope);
        assertNotNull(parsed);
        try {
            SessionCrypto.decrypt("mat-khau-123".toCharArray(), parsed);
            fail("Sua header (iterations) phai lam giai ma that bai nho AAD");
        } catch (AEADBadTagException expected) {
        }
    }

    @Test
    public void saltAndIvAreRandomPerExport() throws Exception {
        SessionCrypto.Encrypted first =
                SessionCrypto.encrypt("mat-khau-123".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        SessionCrypto.Encrypted second =
                SessionCrypto.encrypt("mat-khau-123".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        assertFalse(java.util.Arrays.equals(first.salt, second.salt));
        assertFalse(java.util.Arrays.equals(first.iv, second.iv));
        assertFalse(java.util.Arrays.equals(first.ciphertext, second.ciphertext));
    }

    @Test
    public void legacyPlainExportIsNotDetectedAsEncrypted() {
        String legacy = "{\"format\":2,\"exported_at\":1,\"files\":{"
                + "\"authentication\":\"dGVzdA==\"}}";
        assertFalse(SessionCrypto.looksEncrypted(legacy));
        assertNull(SessionCrypto.parseEnvelope(legacy));
        assertFalse(SessionCrypto.looksEncrypted(null));
        assertNull(SessionCrypto.parseEnvelope(null));
        assertNull(SessionCrypto.parseEnvelope("khong phai json"));
    }

    @Test
    public void malformedEnvelopeIsRejected() throws Exception {
        SessionCrypto.Encrypted encrypted =
                SessionCrypto.encrypt("mat-khau-123".toCharArray(), PLAINTEXT, TEST_ITERATIONS);
        String envelope = SessionCrypto.toEnvelopeJson(encrypted, 0L);

        // Iterations ngoai gioi han chap nhan (chan file gia mao lam treo may).
        assertNull(SessionCrypto.parseEnvelope(envelope.replace(
                "\"iterations\": " + TEST_ITERATIONS, "\"iterations\": 999999999")));
        assertNull(SessionCrypto.parseEnvelope(envelope.replace(
                "\"iterations\": " + TEST_ITERATIONS, "\"iterations\": 100")));
        // Sai version / kdf.
        assertNull(SessionCrypto.parseEnvelope(
                envelope.replace("\"version\": 1", "\"version\": 2")));
        assertNull(SessionCrypto.parseEnvelope(
                envelope.replace("PBKDF2WithHmacSHA256", "PBKDF2WithHmacSHA1")));
        // Thieu payload.
        assertNull(SessionCrypto.parseEnvelope(
                envelope.replaceAll("\"data\": \"[^\"]*\"", "\"data\": \"\"")));
    }
}
