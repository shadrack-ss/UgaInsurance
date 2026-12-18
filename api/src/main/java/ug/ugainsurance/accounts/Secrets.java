package ug.ugainsurance.accounts;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Hashing for the client's secrets (SDD 5.2.1). A 4-digit PIN has only 10,000 values, so a
 * stolen database alone must not be enough to try them: every PIN and SMS code is first
 * HMAC-ed with a pepper held outside the database, and PINs then go through Argon2id.
 */
@Component
class Secrets {

    private final byte[] pepper;
    private final Argon2PasswordEncoder argon2 = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    Secrets(@Value("${ugainsurance.security.pepper:}") String pepper) {
        if (pepper == null || pepper.length() < 16) {
            throw new IllegalStateException("Set ugainsurance.security.pepper (PIN_PEPPER) to at least 16 characters");
        }
        this.pepper = pepper.getBytes(StandardCharsets.UTF_8);
    }

    String hashPin(String pin) {
        return argon2.encode(hmac("pin:" + pin));
    }

    boolean pinMatches(String pin, String hash) {
        return hash != null && argon2.matches(hmac("pin:" + pin), hash);
    }

    /** SMS codes live 5 minutes and allow 5 tries, so a keyed fast hash is enough. */
    String hashCode(String phone, String purpose, String code) {
        return hmac("otp:" + phone + ":" + purpose + ":" + code);
    }

    static boolean sameHash(String a, String b) {
        return a != null && b != null
                && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Refresh tokens are long random values, so a plain SHA-256 is enough to store them. */
    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String hmac(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
