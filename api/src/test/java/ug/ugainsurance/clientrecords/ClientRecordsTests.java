package ug.ugainsurance.clientrecords;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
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
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * The client list and record (FR-S-12): a reason is needed to open a record and a further one for the full
 * National ID, and both are logged. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class ClientRecordsTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaffSignInService signIn;

    @Autowired
    ClientDirectory directory;

    UUID insurer;
    UUID client;
    String surname;
    static final String NIN = "CM12345678ABCD";

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        surname = "Zzrecord" + ThreadLocalRandom.current().nextInt(100000, 999999);
        client = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Amina', ?, 'x', 'active') returning id", UUID.class, insurer,
                "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999)), surname);
        InsurerContext.callAs(insurer, () -> directory.setNationalId(client, NIN));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from record_view where client_id = ?", client);
        jdbc.update("delete from clients where id = ?", client);
    }

    @Test
    void theListNeedsNoReasonAndShowsOnlyAMaskedPhone() throws Exception {
        staff(get("/v1/staff/clients?q=" + surname.toLowerCase()), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Amina " + surname))
                .andExpect(jsonPath("$[0].maskedPhone").value(org.hamcrest.Matchers.containsString("•")));
        staff(get("/v1/staff/clients?q=a"), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("search_too_short"));
        staff(get("/v1/staff/clients?q=" + surname), null, StaffAuth.CONTENT_EDITOR)
                .andExpect(status().isForbidden());
    }

    @Test
    void aRecordOpensOnlyWithAReasonAndTheOpeningIsLogged() throws Exception {
        staff(post("/v1/staff/clients/" + client + "/open"), Map.of("reason", "ok"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("reason_required"));
        assertThat(jdbc.queryForObject("select count(*) from record_view where client_id = ?", Integer.class, client)).isZero();

        staff(post("/v1/staff/clients/" + client + "/open"), Map.of("reason", "Client phoned about claim CLM-1"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Amina " + surname))
                .andExpect(jsonPath("$.maskedNationalId").value(org.hamcrest.Matchers.containsString("•")))
                .andExpect(jsonPath("$.maskedNationalId").value(org.hamcrest.Matchers.not(NIN)))
                .andExpect(jsonPath("$.recentViews[0].reason").value("Client phoned about claim CLM-1"));
        assertThat(jdbc.queryForObject("select count(*) from record_view where client_id = ? and not full_id_shown", Integer.class, client))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from audit_events where action = 'client_record_opened' and entity_id = ?",
                Integer.class, client)).isEqualTo(1);
    }

    @Test
    void theFullIdNeedsTheRecordOpenedFirstAndAFurtherReason() throws Exception {
        staff(post("/v1/staff/clients/" + client + "/full-id"), Map.of("reason", "Matching against the core system"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("open_record_first"));
        staff(post("/v1/staff/clients/" + client + "/open"), Map.of("reason", "Checking a payout query"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk());
        // Another person who has not opened it cannot borrow the first person's opening
        staff(post("/v1/staff/clients/" + client + "/full-id"), Map.of("reason", "Matching against the core system"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isConflict());
        staff(post("/v1/staff/clients/" + client + "/full-id"), Map.of("reason", "short"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isBadRequest());
        staff(post("/v1/staff/clients/" + client + "/full-id"), Map.of("reason", "Matching against the core system"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.nationalId").value(NIN));
        assertThat(jdbc.queryForObject("select count(*) from record_view where client_id = ? and full_id_shown", Integer.class, client))
                .isEqualTo(1);
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }
}
