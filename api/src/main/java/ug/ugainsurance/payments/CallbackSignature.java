package ug.ugainsurance.payments;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Signs and checks provider callbacks (EIR-02): an HMAC-SHA256 of {@code timestamp + "." + body}
 * with a secret shared with the provider. A callback older than 5 minutes is refused, so a copied
 * callback cannot be replayed later.
 */
@Component
public class CallbackSignature {

    static final Duration MAX_AGE = Duration.ofMinutes(5);

    private final byte[] secret;

    CallbackSignature(@Value("${ugainsurance.payments.callback-secret:}") String secret) {
        if (secret == null || secret.length() < 16) {
            throw new IllegalStateException("Set ugainsurance.payments.callback-secret (MOMO_CALLBACK_SECRET) to at least 16 characters");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(long epochSeconds, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((epochSeconds + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean valid(String timestamp, String signature, String body) {
        if (timestamp == null || signature == null || body == null) {
            return false;
        }
        long at;
        try {
            at = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        long age = Instant.now().getEpochSecond() - at;
        if (age > MAX_AGE.toSeconds() || age < -60) {
            return false;
        }
        return MessageDigest.isEqual(sign(at, body).getBytes(StandardCharsets.UTF_8),
                signature.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
