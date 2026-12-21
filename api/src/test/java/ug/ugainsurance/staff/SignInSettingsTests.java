package ug.ugainsurance.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.configuration.InsurerDirectory;

/**
 * Sign-in provider settings (FR-S-19): validated, kept from locking the asker out, and applied only when a second
 * administrator agrees. The original settings are put back after each test. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class SignInSettingsTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    @Autowired
    InsurerDirectory insurers;

    UUID insurer;
    Map<String, Object> original;

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        var s = insurers.findById(insurer).orElseThrow().staffSignIn().orElseThrow();
        original = new LinkedHashMap<>(Map.of("provider", s.provider(), "domain", s.domain(), "issuer", s.issuer(), "audience", s.audience(),
                "clientId", s.clientId(), "requireSecondFactor", s.requireSecondFactor()));
    }

    @AfterEach
    void restore() {
        insurers.saveStaffSignIn(insurer, original);
        jdbc.update("delete from approval where entity = 'insurers' and entity_id = ?", insurer);
    }

    private Map<String, Object> change(String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>(original);
        m.put(key, value);
        m.put("reason", "The dashboard client was recreated at the provider");
        return m;
    }

    @Test
    void badSettingsAreRefusedBeforeAnyoneIsAsked() throws Exception {
        staff(post("/v1/staff/sign-in-settings"), change("issuer", "http://evil.example.com/realms/x"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_issuer"));
        staff(post("/v1/staff/sign-in-settings"), change("provider", "facebook"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_provider"));
        staff(post("/v1/staff/sign-in-settings"), change("domain", "other.co.ug"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("would_lock_you_out"));
        staff(post("/v1/staff/sign-in-settings"), change("clientId", "x"), StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isForbidden());
    }

    @Test
    void aChangeAppliesOnlyWhenASecondAdministratorAgrees() throws Exception {
        JsonNode asked = read(staff(post("/v1/staff/sign-in-settings"), change("clientId", "ugainsurance-dashboard-2"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isOk()));
        staff(get("/v1/staff/sign-in-settings"), null, StaffAuth.ADMINISTRATOR)
                .andExpect(jsonPath("$.current.clientId").value(original.get("clientId")))
                .andExpect(jsonPath("$.pending.length()").value(1));
        String id = asked.get("id").asString();
        staff(post("/v1/staff/approvals/" + id + "/approve"), Map.of("reason", "ok"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own_request"));
        staff(post("/v1/staff/approvals/" + id + "/approve"), Map.of("reason", "Checked with the provider"), StaffAuth.ADMINISTRATOR2)
                .andExpect(status().isOk());
        staff(get("/v1/staff/sign-in-settings"), null, StaffAuth.ADMINISTRATOR)
                .andExpect(jsonPath("$.current.clientId").value("ugainsurance-dashboard-2")).andExpect(jsonPath("$.pending.length()").value(0));
        assertThat(jdbc.queryForObject("select settings->'staffSignIn'->>'clientId' from insurers where id = ?", String.class, insurer))
                .isEqualTo("ugainsurance-dashboard-2");
    }

    @Test
    void aRefusedChangeLeavesSignInAsItWas() throws Exception {
        String id = read(staff(post("/v1/staff/sign-in-settings"), change("clientId", "ugainsurance-dashboard-3"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isOk())).get("id").asString();
        staff(post("/v1/staff/approvals/" + id + "/reject"), Map.of("reason", "That client ID is not the one at the provider"), StaffAuth.ADMINISTRATOR2)
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select settings->'staffSignIn'->>'clientId' from insurers where id = ?", String.class, insurer))
                .isEqualTo(original.get("clientId"));
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
