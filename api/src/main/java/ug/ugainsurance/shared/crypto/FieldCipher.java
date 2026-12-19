package ug.ugainsurance.shared.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts sensitive fields in the application before they reach the database (SDD 5.2.3 iii):
 * National ID numbers with the general key, health answers with their own key, so a database
 * copy alone reveals neither. AES-256-GCM; each value carries a key byte and a fresh 12-byte IV.
 * Keys come from the environment for now (KMS later, SDD 6.6 vi).
 */
@Component
public class FieldCipher {

    public enum Key { GENERAL, HEALTH }

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec general;
    private final SecretKeySpec health;
    private final SecureRandom random = new SecureRandom();

    public FieldCipher(@Value("${ugainsurance.security.field-key:}") String generalKey,
                       @Value("${ugainsurance.security.health-key:}") String healthKey) {
        this.general = key(generalKey, "ugainsurance.security.field-key (FIELD_KEY)");
        this.health = key(healthKey, "ugainsurance.security.health-key (HEALTH_KEY)");
        if (java.util.Arrays.equals(general.getEncoded(), health.getEncoded())) {
            throw new IllegalStateException("The health key must differ from the general field key");
        }
    }

    public byte[] encrypt(Key key, String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, spec(key), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(new byte[] {(byte) key.ordinal()});
            byte[] body = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(1 + IV_BYTES + body.length).put((byte) key.ordinal()).put(iv).put(body).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt", e);
        }
    }

    public String decrypt(byte[] sealed) {
        try {
            ByteBuffer in = ByteBuffer.wrap(sealed);
            Key key = Key.values()[in.get()];
            byte[] iv = new byte[IV_BYTES];
            in.get(iv);
            byte[] body = new byte[in.remaining()];
            in.get(body);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, spec(key), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(new byte[] {(byte) key.ordinal()});
            return new String(c.doFinal(body), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new IllegalStateException("Could not decrypt a protected field", e);
        }
    }

    private SecretKeySpec spec(Key key) {
        return key == Key.HEALTH ? health : general;
    }

    private static SecretKeySpec key(String base64, String name) {
        byte[] bytes;
        try {
            bytes = base64 == null ? new byte[0] : Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            bytes = new byte[0];
        }
        if (bytes.length != 32) {
            throw new IllegalStateException("Set " + name + " to 32 random bytes in Base64 (openssl rand -base64 32)");
        }
        return new SecretKeySpec(bytes, "AES");
    }
}
