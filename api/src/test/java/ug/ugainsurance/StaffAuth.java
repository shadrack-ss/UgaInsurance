package ug.ugainsurance;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import ug.ugainsurance.shared.security.ActorAuthentication;
import ug.ugainsurance.staff.StaffSignInService;

import java.time.Instant;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/** Signs a MockMvc request in as one of the seeded demo staff, as a Keycloak token would. */
public final class StaffAuth {

    public static final String UNDERWRITER = "16c67d45-67ab-5ef7-b56e-30414f04ecaf";
    public static final String CLAIMS_OFFICER = "637efb98-e807-57f6-ab10-cdbdfadae35d";
    public static final String CLAIMS_MANAGER = "60510aca-b30a-537a-b055-f32dc75b1a2a";
    public static final String CONTENT_EDITOR = "166b1a5b-e98e-5725-813c-44a6c366d3aa";
    public static final String COMPLIANCE_OFFICER = "0f2db0e3-3d0e-5a0b-b0df-58903f0b8233";
    public static final String ADMINISTRATOR = "8bcfd045-31fd-5f75-984b-5b65bba30fd3";
    public static final String ADMINISTRATOR2 = "7e86047c-7869-5cf6-9150-86ed41946817";
    public static final String UNDERWRITER2 = "9fcb0525-60e9-5d86-b24a-ec2f09a1ced3";
    public static final String CLAIMS_OFFICER2 = "6e2cb01c-cecb-54a2-92d7-b7708e9a2ba8";

    private StaffAuth() {
    }

    public static RequestPostProcessor as(StaffSignInService signIn, String subject) {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "RS256").issuer("http://localhost:8180/realms/ugainsurance")
                .subject(subject).audience(List.of("ugainsurance-api")).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
                .claim("email", "staff@demo.ugainsurance.test").claim("email_verified", true).build();
        ActorAuthentication auth = signIn.authenticate(jwt);
        return authentication(auth);
    }
}
