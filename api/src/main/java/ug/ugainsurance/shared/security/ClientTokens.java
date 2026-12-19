package ug.ugainsurance.shared.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.web.ApiException;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Tokens the API issues to clients itself (SDD 5.2.1 iii): a 15-minute access token after phone
 * and PIN, and a 10-minute ticket after an SMS code is confirmed, which the next step (register,
 * new device, PIN reset) must present. Both are HS256 JWTs signed with
 * {@code ugainsurance.security.client-token-secret}. Staff tokens come from the identity provider.
 */
@Component
public class ClientTokens {

    public static final String ISSUER = "urn:ugainsurance:api";
    public static final Duration ACCESS_LIFETIME = Duration.ofMinutes(15);
    public static final Duration TICKET_LIFETIME = Duration.ofMinutes(10);

    /**
     * What a confirmed SMS code proves: this phone, for this purpose, at this insurer. codeId names
     * the SMS code row, so the step that uses the ticket can make sure it is used only once.
     */
    public record Ticket(String phone, String purpose, UUID insurerId, UUID codeId) {
    }

    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ClientTokens(@Value("${ugainsurance.security.client-token-secret:}") String secret) {
        this(secret, Clock.systemUTC());
    }

    ClientTokens(String secret, Clock clock) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Set ugainsurance.security.client-token-secret (CLIENT_TOKEN_SECRET) to at least 32 bytes");
        }
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        this.clock = clock;
    }

    public String accessToken(UUID clientId, UUID insurerId, String deviceId) {
        Instant now = clock.instant();
        return encode(JwtClaimsSet.builder()
                .issuer(ISSUER).subject(clientId.toString()).issuedAt(now).expiresAt(now.plus(ACCESS_LIFETIME))
                .claim("typ", "access").claim("ins", insurerId.toString()).claim("did", deviceId)
                .build());
    }

    public String ticket(String phone, String purpose, UUID insurerId, UUID codeId) {
        Instant now = clock.instant();
        return encode(JwtClaimsSet.builder()
                .issuer(ISSUER).subject(phone).issuedAt(now).expiresAt(now.plus(TICKET_LIFETIME))
                .id(codeId.toString())
                .claim("typ", "ticket").claim("purpose", purpose).claim("ins", insurerId.toString())
                .build());
    }

    /** Checks a ticket for the given purpose and insurer; throws a 401 problem if it is not one. */
    public Ticket readTicket(String token, String purpose, UUID insurerId) {
        try {
            Jwt jwt = decoder.decode(token);
            if ("ticket".equals(jwt.getClaimAsString("typ")) && purpose.equals(jwt.getClaimAsString("purpose"))
                    && insurerId.toString().equals(jwt.getClaimAsString("ins"))) {
                return new Ticket(jwt.getSubject(), purpose, insurerId, UUID.fromString(jwt.getId()));
            }
        } catch (JwtException e) {
            // fall through: expired, forged or malformed
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "ticket_invalid",
                "This step has expired. Ask for a new SMS code.", "ticket");
    }

    /** The decoder Spring Security uses for client access tokens: tickets are refused here. */
    JwtDecoder accessTokenDecoder() {
        NimbusJwtDecoder access = decoder;
        OAuth2TokenValidator<Jwt> onlyAccess = jwt -> "access".equals(jwt.getClaimAsString("typ"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Not an access token", null));
        return token -> {
            Jwt jwt = access.decode(token);
            OAuth2TokenValidatorResult result = new DelegatingOAuth2TokenValidator<>(onlyAccess).validate(jwt);
            if (result.hasErrors()) {
                throw new org.springframework.security.oauth2.jwt.BadJwtException("Not an access token");
            }
            return jwt;
        };
    }

    private String encode(JwtClaimsSet claims) {
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
