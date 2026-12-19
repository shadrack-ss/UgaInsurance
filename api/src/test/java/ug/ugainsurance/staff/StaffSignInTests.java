package ug.ugainsurance.staff;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.ActorAuthentication;
import ug.ugainsurance.shared.security.ClientTokens;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Staff sign-in rules (SRS FR-S-19, SDD 5.2.1 iv) and the health-data permission (FR-S-18),
 * against the dev seed: the demo insurer trusts the local Keycloak realm for
 * demo.ugainsurance.test, and the ten Keycloak users are linked by their fixed user IDs.
 * Tokens are built here as Keycloak would issue them; the signature check is Spring's.
 */
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@SpringBootTest
class StaffSignInTests {

    static final String ISSUER = "http://localhost:8180/realms/ugainsurance";
    static final String UNDERWRITER = "16c67d45-67ab-5ef7-b56e-30414f04ecaf";
    static final String UNDERWRITER2 = "9fcb0525-60e9-5d86-b24a-ec2f09a1ced3";
    static final String ADMINISTRATOR = "8bcfd045-31fd-5f75-984b-5b65bba30fd3";

    @Autowired
    StaffSignInService signIn;

    @Autowired
    HealthDataAccess health;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    MockMvc mvc;

    @Autowired
    ClientTokens clientTokens;

    @Autowired
    ug.ugainsurance.configuration.InsurerDirectory insurers;

    @Test
    void theInsurersIssuerIsTrusted() {
        assertThat(signIn.trustedIssuers()).contains(ISSUER);
        assertThat(signIn.audienceFor(ISSUER)).isEqualTo("ugainsurance-api");
    }

    @Test
    void aLinkedStaffMemberInTheDomainIsLetIn() {
        ActorAuthentication auth = signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, "demo.ugainsurance.test"));
        assertThat(auth.problem()).isNull();
        assertThat(auth.actor().type()).isEqualTo("staff");
        assertThat(auth.actor().role()).isEqualTo("underwriter");
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactlyInAnyOrder("STAFF", "ROLE_UNDERWRITER");
    }

    @Test
    void anEmailOutsideTheDomainIsRefused() {
        assertThat(signIn.authenticate(token(UNDERWRITER, "grace@gmail.com", true, null)).problem()).isEqualTo("wrong_domain");
    }

    @Test
    void anUnverifiedEmailIsRefused() {
        assertThat(signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", false, null)).problem())
                .isEqualTo("wrong_domain");
    }

    @Test
    void aHostedDomainThatDoesNotMatchIsRefused() {
        assertThat(signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, "other.co.ug")).problem())
                .isEqualTo("wrong_domain");
    }

    @Test
    @Transactional
    void aSecondFactorIsRequiredWhereTheInsurerAsksForIt() {
        jdbc.update("update insurers set settings = jsonb_set(settings, '{staffSignIn,requireSecondFactor}', 'true') where code = 'demo'");
        insurers.evict("demo");
        try {
            Jwt passwordOnly = token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, null);
            assertThat(signIn.authenticate(passwordOnly).problem()).isEqualTo("second_factor_required");
            Jwt withOtp = Jwt.withTokenValue("t").header("alg", "RS256").issuer(ISSUER).subject(UNDERWRITER)
                    .claim("email", "underwriter@demo.ugainsurance.test").claim("email_verified", true)
                    .claim("amr", java.util.List.of("pwd", "otp")).build();
            assertThat(signIn.authenticate(withOtp).problem()).isNull();
        } finally {
            insurers.evict("demo");
        }
    }

    @Test
    void someoneNotLinkedHasNoAccessYet() {
        ActorAuthentication auth = signIn.authenticate(token(UUID.randomUUID().toString(), "new.person@demo.ugainsurance.test", true, null));
        assertThat(auth.problem()).isEqualTo("no_access");
        assertThat(auth.getAuthorities()).isEmpty();
    }

    @Test
    @Transactional
    void someoneRemovedHasNoAccess() {
        jdbc.update("update staff_users set removed_at = now() where idp_subject = ?", UNDERWRITER2);
        assertThat(signIn.authenticate(token(UNDERWRITER2, "underwriter2@demo.ugainsurance.test", true, null)).problem())
                .isEqualTo("no_access");
    }

    @Test
    void onlyPermittedUnderwritersAndClaimsOfficersSeeHealthData() {
        assertThat(health.canSee(actor(UNDERWRITER))).isTrue();
        assertThat(health.canSee(actor(UNDERWRITER2))).isFalse();
        assertThat(health.canSee(actor(ADMINISTRATOR))).isFalse();
        assertThat(health.canSee(Actor.client(UUID.randomUUID()))).isFalse();
    }

    @Test
    void staffMeShowsTheRoleOrWhyThereIsNoAccess() throws Exception {
                ActorAuthentication ok = signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, null));
        mvc.perform(get("/v1/staff/me").with(authentication(ok)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("underwriter"))
                .andExpect(jsonPath("$.healthAccess").value(true))
                .andExpect(jsonPath("$.approvalLimitUgx").value(5000000));

        ActorAuthentication refused = signIn.authenticate(token(UUID.randomUUID().toString(), "x@demo.ugainsurance.test", true, null));
        mvc.perform(get("/v1/staff/me").with(authentication(refused)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("no_access"));
        mvc.perform(get("/v1/staff/anything").with(authentication(refused)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("no_access"));
    }

    @Test
    void refusedSignInsAreRecordedForAdministrators() throws Exception {
        ActorAuthentication refused = signIn.authenticate(token(UUID.randomUUID().toString(), "stranger@gmail.com", true, null));
        mvc.perform(get("/v1/staff/me").with(authentication(refused))).andExpect(status().isForbidden());
        ActorAuthentication admin = signIn.authenticate(token(ADMINISTRATOR, "administrator@demo.ugainsurance.test", true, null));
        mvc.perform(get("/v1/staff/security/refused-sign-ins").with(authentication(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reason").value("wrong_domain"))
                .andExpect(jsonPath("$[0].account").value("st•••@gmail.com"));
        ActorAuthentication underwriter = signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, null));
        mvc.perform(get("/v1/staff/security/refused-sign-ins").with(authentication(underwriter))).andExpect(status().isForbidden());
    }

    @Test
    void clientTokensDoNotOpenStaffEndpointsAndStaffDoNotOpenClientOnes() throws Exception {
                UUID demo = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        String client = clientTokens.accessToken(UUID.randomUUID(), demo, "d");
        mvc.perform(get("/v1/staff/me").header("Authorization", "Bearer " + client)).andExpect(status().isForbidden());
        mvc.perform(get("/v1/staff/applications").header("Authorization", "Bearer " + client)).andExpect(status().isForbidden());

        ActorAuthentication staff = signIn.authenticate(token(UNDERWRITER, "underwriter@demo.ugainsurance.test", true, null));
        mvc.perform(get("/v1/me").with(authentication(staff))).andExpect(status().isForbidden());
    }

    @Test
    void aTokenFromAnotherInsurerIsRefused() throws Exception {
        jdbc.update("insert into insurers (code, name) values ('other-ins', 'Other Insurer') on conflict (code) do nothing");
        try {
                        UUID demo = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
            String client = clientTokens.accessToken(UUID.randomUUID(), demo, "d");
            mvc.perform(get("/v1/me").header("Authorization", "Bearer " + client).header("X-Insurer", "other-ins"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("insurer_mismatch"));
        } finally {
            jdbc.update("delete from insurers where code = 'other-ins'");
        }
    }

    private Actor actor(String idpSubject) {
        Map<String, Object> row = jdbc.queryForMap("select id, role from staff_users where idp_subject = ?", idpSubject);
        return Actor.staff((UUID) row.get("id"), (String) row.get("role"));
    }

    private static Jwt token(String subject, String email, boolean verified, String hd) {
        Jwt.Builder b = Jwt.withTokenValue("test").header("alg", "RS256").issuer(ISSUER).subject(subject)
                .audience(java.util.List.of("ugainsurance-api")).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300))
                .claim("email", email).claim("email_verified", verified);
        if (hd != null) {
            b.claim("hd", hd);
        }
        return b.build();
    }
}
