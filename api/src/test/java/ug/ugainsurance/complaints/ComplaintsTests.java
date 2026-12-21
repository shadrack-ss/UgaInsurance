package ug.ugainsurance.complaints;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.time.LocalDate;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.staff.StaffSignInService;

/** Complaints (FR-S-14): a reply-by date, a written answer, escalation, and the way on to the regulator. Uses the local database. */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class ComplaintsTests {

    static final String TEXT = "My claim has waited a month and nobody has called me back.";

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

    UUID insurer;
    UUID client;
    String token;

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        client = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Test', 'Client', 'x', 'active') returning id", UUID.class, insurer,
                "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999)));
        token = tokens.accessToken(client, insurer, "complaint-test-device");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from complaint where client_id = ?", client);
        jdbc.update("delete from notifications where client_id = ?", client);
        jdbc.update("delete from clients where id = ?", client);
    }

    @Test
    void aComplaintGetsAReplyByDateAndTheClientIsTold() throws Exception {
        call(post("/v1/complaints"), Map.of("body", "too short"), token).andExpect(status().isBadRequest());
        JsonNode made = read(call(post("/v1/complaints"), Map.of("body", TEXT), token).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("open")).andExpect(jsonPath("$.stage").value("We are looking at it"))
                .andExpect(jsonPath("$.ifNotSatisfied").value(org.hamcrest.Matchers.containsString("Insurance Regulatory Authority"))));
        assertThat(LocalDate.parse(made.get("replyBy").asString())).isEqualTo(LocalDate.now(Complaints.KAMPALA).plusDays(Complaints.REPLY_DAYS));
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'complaint_received'",
                Integer.class, client)).isEqualTo(1);
        call(get("/v1/complaints"), null, token).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void theQueueShowsWhatIsPastItsDateAndSomeoneAnswers() throws Exception {
        String id = read(call(post("/v1/complaints"), Map.of("body", TEXT), token).andExpect(status().isCreated())).get("id").asString();
        staff(get("/v1/staff/complaints"), null, StaffAuth.UNDERWRITER).andExpect(status().isForbidden());
        staff(get("/v1/staff/complaints?view=open"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='" + id + "')].overdue").value(false));
        jdbc.update("update complaint set reply_by = current_date - 2 where id = ?::uuid", id);
        staff(get("/v1/staff/complaints?view=open"), null, StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(jsonPath("$[?(@.id=='" + id + "')].overdue").value(true));

        // The client sees no answer until there is one
        call(get("/v1/complaints/" + id), null, token).andExpect(jsonPath("$.response").doesNotExist());
        staff(post("/v1/staff/complaints/" + id + "/respond"), Map.of("response", "short"), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isBadRequest());
        staff(post("/v1/staff/complaints/" + id + "/respond"),
                Map.of("response", "We are sorry. A claims officer has been asked to call you today."), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("answered"));
        call(get("/v1/complaints/" + id), null, token).andExpect(jsonPath("$.stage").value("Answered"))
                .andExpect(jsonPath("$.response").value(org.hamcrest.Matchers.containsString("We are sorry")));
        staff(post("/v1/staff/complaints/" + id + "/respond"),
                Map.of("response", "We are sorry. A claims officer has been asked to call you today."), StaffAuth.COMPLIANCE_OFFICER)
                .andExpect(status().isConflict());
        staff(post("/v1/staff/complaints/" + id + "/close"), null, StaffAuth.COMPLIANCE_OFFICER).andExpect(jsonPath("$.status").value("closed"));
    }

    @Test
    void aComplaintCanBeEscalatedAndStillAnswered() throws Exception {
        String id = read(call(post("/v1/complaints"), Map.of("body", TEXT), token).andExpect(status().isCreated())).get("id").asString();
        staff(post("/v1/staff/complaints/" + id + "/escalate"), Map.of("to", ""), StaffAuth.CLAIMS_MANAGER).andExpect(status().isBadRequest());
        staff(post("/v1/staff/complaints/" + id + "/escalate"), Map.of("to", "The principal officer"), StaffAuth.CLAIMS_MANAGER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("escalated"))
                .andExpect(jsonPath("$.escalatedTo").value("The principal officer"));
        call(get("/v1/complaints/" + id), null, token).andExpect(jsonPath("$.stage").value("With a senior officer"));
        staff(post("/v1/staff/complaints/" + id + "/escalate"), Map.of("to", "Again"), StaffAuth.CLAIMS_MANAGER).andExpect(status().isConflict());
        staff(post("/v1/staff/complaints/" + id + "/respond"),
                Map.of("response", "The principal officer has looked at it and will pay within a week."), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isOk());
    }

    @Test
    void aClientSeesOnlyTheirOwnComplaints() throws Exception {
        String id = read(call(post("/v1/complaints"), Map.of("body", TEXT), token).andExpect(status().isCreated())).get("id").asString();
        UUID other = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Other', 'Client', 'x', 'active') returning id", UUID.class, insurer,
                "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999)));
        try {
            call(get("/v1/complaints/" + id), null, tokens.accessToken(other, insurer, "other-device")).andExpect(status().isNotFound());
        } finally {
            jdbc.update("delete from clients where id = ?", other);
        }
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
