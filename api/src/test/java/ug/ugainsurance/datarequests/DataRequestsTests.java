package ug.ugainsurance.datarequests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * Copy, correction and deletion requests (FR-A-05, FR-S-13): identity first, a copy that reaches only the client
 * through a signed SMS link, health corrections that only a permitted officer can finish, and a deletion letter that
 * says what went and what stayed. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class DataRequestsTests {

    static final String NIN = "CM98765432WXYZ";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClientTokens tokens;

    @Autowired
    StaffSignInService signIn;

    @Autowired
    ClientDirectory directory;

    UUID insurer;
    UUID client;
    String token;

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        client = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Grace', 'Namatovu', 'x', 'active') returning id", UUID.class, insurer,
                "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999)));
        InsurerContext.callAs(insurer, () -> directory.setNationalId(client, NIN));
        token = tokens.accessToken(client, insurer, "data-test-device");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from data_request where client_id = ?", client);
        jdbc.update("delete from consent where client_id = ?", client);
        jdbc.update("delete from complaint where client_id = ?", client);
        jdbc.update("delete from notifications where client_id = ?", client);
        jdbc.update("delete from clients where id = ?", client);
    }

    @Test
    void aCopyNeedsTheIdentityCheckThenReachesOnlyTheClientThroughTheSmsLink() throws Exception {
        String id = request("copy", null, false);
        call(post("/v1/data-requests"), Map.of("type", "copy"), token).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("request_open"));
        staff(get("/v1/staff/data-requests"), null, StaffAuth.UNDERWRITER2).andExpect(status().isForbidden());
        staff(post("/v1/staff/data-requests/" + id + "/complete"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("identity_not_checked"));
        staff(post("/v1/staff/data-requests/" + id + "/verify-identity"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.identityChecked").value(true));
        staff(post("/v1/staff/data-requests/" + id + "/complete"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.copyReady").value(true));

        // The officer's own view carries no copy; the client gets a link by SMS
        String sms = jdbc.queryForObject("select body from notifications where client_id = ? and channel = 'sms' "
                + "and template = 'data_request_done'", String.class, client);
        Matcher m = Pattern.compile("(/v1/data-copies/[^ ]+)").matcher(sms);
        assertThat(m.find()).isTrue();
        String link = m.group(1);
        mvc.perform(get(link)).andExpect(status().isOk())
                .andExpect(jsonPath("$['About you'].nationalId").value(NIN))
                .andExpect(jsonPath("$['About you'].surname").value("Namatovu"))
                .andExpect(jsonPath("$['What you agreed to']").exists())
                .andExpect(jsonPath("$['Your claims']").exists());
        mvc.perform(get(link.replaceAll("sig=.", "sig=x"))).andExpect(status().isNotFound());
        mvc.perform(get(link.replaceAll("expires=\\d+", "expires=1"))).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select downloaded_at from data_request where id = ?::uuid", Object.class, id)).isNotNull();
        call(get("/v1/data-requests"), null, token).andExpect(jsonPath("$[0].stage").value("Done"));
    }

    @Test
    void aNameCorrectionIsMadeByTheComplianceOfficerAfterTheCheck() throws Exception {
        call(post("/v1/data-requests"), Map.of("type", "correction", "details", "short"), token).andExpect(status().isBadRequest());
        String id = request("correction", "My surname is spelled Namatovu with one v, not two.", false);
        staff(post("/v1/staff/data-requests/" + id + "/correct-profile"), Map.of("surname", "Namatovu"), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("identity_not_checked"));
        staff(post("/v1/staff/data-requests/" + id + "/verify-identity"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/data-requests/" + id + "/correct-profile"), Map.of("surname", "Namatovu-Kato"), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk());
        staff(post("/v1/staff/data-requests/" + id + "/complete"), Map.of("note", "Thank you for telling us."), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select surname from clients where id = ?", String.class, client)).isEqualTo("Namatovu-Kato");
        call(get("/v1/data-requests"), null, token).andExpect(jsonPath("$[0].letter").value(org.hamcrest.Matchers.containsString("Thank you")));
    }

    @Test
    void aHealthCorrectionIsHiddenFromTheComplianceOfficerAndFinishedOnlyByThePermittedOfficerItIsRoutedTo() throws Exception {
        String id = request("correction", "My blood pressure answer was wrong, it should say I take no medicine.", true);
        staff(get("/v1/staff/data-requests/" + id), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(jsonPath("$.detailsHidden").value(true)).andExpect(jsonPath("$.details").doesNotExist());
        staff(post("/v1/staff/data-requests/" + id + "/verify-identity"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/data-requests/" + id + "/correct-profile"), Map.of("surname", "X"), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not_a_profile_correction"));
        staff(post("/v1/staff/data-requests/" + id + "/complete"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("not_routed_to_you"));
        // An officer without the permission cannot be chosen
        staff(post("/v1/staff/data-requests/" + id + "/route"), Map.of("staffId", staffId("claims.officer2")), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("no_health_permission"));
        staff(post("/v1/staff/data-requests/" + id + "/route"), Map.of("staffId", staffId("claims.officer")), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.routedTo").isNotEmpty());
        // The routed officer sees it, in full, and the other officer does not
        staff(get("/v1/staff/data-requests"), null, StaffAuth.CLAIMS_OFFICER).andExpect(jsonPath("$[0].id").value(id));
        staff(get("/v1/staff/data-requests/" + id), null, StaffAuth.CLAIMS_OFFICER2).andExpect(status().isForbidden());
        staff(get("/v1/staff/data-requests/" + id), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(jsonPath("$.details").value(org.hamcrest.Matchers.containsString("blood pressure")));
        staff(post("/v1/staff/data-requests/" + id + "/complete"), Map.of("note", "The answer is corrected."), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("completed"));
    }

    @Test
    void aDeletionWithNothingToKeepClosesTheAccountAndTheLetterSaysWhatWent() throws Exception {
        jdbc.update("insert into notifications (insurer_id, client_id, channel, template, body, status) values (?, ?, 'sms', 'x', 'hello', 'sent')",
                insurer, client);
        String id = request("deletion", null, false);
        staff(post("/v1/staff/data-requests/" + id + "/verify-identity"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isOk());
        JsonNode done = read(staff(post("/v1/staff/data-requests/" + id + "/complete"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isOk()));
        assertThat(done.get("letter").asString()).contains("We deleted").contains("Your account is closed").contains("We kept, and why")
                .contains("what you agreed to");
        assertThat(jdbc.queryForObject("select status || ':' || first_name || ':' || coalesce(national_id_enc::text, 'none') from clients where id = ?",
                String.class, client)).isEqualTo("closed:Deleted:none");
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and body = 'hello'", Integer.class, client)).isZero();
    }

    @Test
    void aRequestCanBeRefusedWithAReasonTheClientReads() throws Exception {
        String id = request("copy", null, false);
        staff(post("/v1/staff/data-requests/" + id + "/reject"), Map.of("reason", "no"), StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isBadRequest());
        staff(post("/v1/staff/data-requests/" + id + "/reject"), Map.of("reason", "We could not reach you on the phone number we hold."),
                StaffAuth.COMPLIANCE_OFFICER).andExpect(status().isOk());
        call(get("/v1/data-requests"), null, token).andExpect(jsonPath("$[0].status").value("rejected"))
                .andExpect(jsonPath("$[0].letter").value(org.hamcrest.Matchers.containsString("could not reach you")));
    }

    private UUID staffId(String local) {
        return jdbc.queryForObject("select id from staff_users where email = ?", UUID.class, local + "@demo.ugainsurance.test");
    }

    private String request(String type, String details, boolean health) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("type", type);
        body.put("details", details);
        body.put("aboutHealth", health);
        return read(call(post("/v1/data-requests"), body, token).andExpect(status().isCreated())).get("id").asString();
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, Object body, String token) throws Exception {
        req.header("X-Insurer", "demo").header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
