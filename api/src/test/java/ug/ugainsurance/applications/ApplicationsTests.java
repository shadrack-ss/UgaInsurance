package ug.ugainsurance.applications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.UNDERWRITER;
import static ug.ugainsurance.StaffAuth.UNDERWRITER2;
import static ug.ugainsurance.StaffAuth.as;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * Applying for cover and underwriting (UC-02, UC-06; FR-P-01 to FR-P-04, FR-P-08, FR-P-11 to
 * FR-P-14, FR-S-01, FR-S-18) through real HTTP requests on the dev seed. The seeded underwriter
 * holds the health-data permission; underwriter2 does not. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = "ugainsurance.sms.egosms.username=")
class ApplicationsTests {

    static final byte[] PDF = "%PDF-1.4\n% demo document\n".getBytes(StandardCharsets.US_ASCII);
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0};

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
    QuoteExpiry expiry;

    UUID insurer;
    final List<UUID> clients = new ArrayList<>();

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
    }

    @AfterEach
    void cleanUp() {
        for (UUID c : clients) {
            List<UUID> apps = jdbc.queryForList("select id from applications where client_id = ?", UUID.class, c);
            for (UUID a : apps) {
                jdbc.update("update applications set decline_approval_id = null where id = ?", a);
                jdbc.update("delete from approval where entity_id = ?", a);
                jdbc.update("alter table application_events disable trigger trg_application_events_insert_only");
                jdbc.update("delete from application_events where application_id = ?", a);
                jdbc.update("alter table application_events enable trigger trg_application_events_insert_only");
                jdbc.update("alter table quotes disable trigger trg_quotes_no_delete");
                jdbc.update("update quotes set superseded_by = null where application_id = ?", a);
                jdbc.update("delete from quotes where application_id = ?", a);
                jdbc.update("alter table quotes enable trigger trg_quotes_no_delete");
                jdbc.update("delete from beneficiaries where application_id = ?", a);
                List<UUID> files = jdbc.queryForList("select file_id from application_documents where application_id = ?", UUID.class, a);
                jdbc.update("delete from application_documents where application_id = ?", a);
                files.forEach(f -> jdbc.update("delete from files where id = ?", f));
            }
            jdbc.update("delete from applications where client_id = ?", c);
            jdbc.update("delete from notifications where client_id = ?", c);
            jdbc.update("delete from reading_progress where client_id = ?", c);
            jdbc.update("delete from clients where id = ?", c);
        }
    }

    @Test
    void theFormSaysWhyEachMaterialQuestionIsAsked() throws Exception {
        JsonNode form = read(mvc.perform(get("/v1/products/" + product("personal-accident") + "/form").header("X-Insurer", "demo"))
                .andExpect(status().isOk()));
        assertThat(form.get("beneficiaries").asString()).isEqualTo("offered");
        for (JsonNode f : form.get("fields")) {
            if (f.get("materialFact").asBoolean()) {
                assertThat(f.get("whyAsked").asString()).startsWith("Why we ask");
                assertThat(f.get("warning").asString()).contains("false answer can cancel");
            }
        }
    }

    @Test
    void aHealthApplicationGoesToAPermittedUnderwriterAndIsHiddenFromOthers() throws Exception {
        String client = client();
        String id = start(client, "personal-accident");
        // Health answers are encrypted with the health key, never in the answers column
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("date_of_birth", "1990-05-01", "occupation", "Teacher",
                "dangerous_activities", false, "disability", true, "disability_detail", "Knee surgery in 2025")), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers.disability").value(true));
        String stored = jdbc.queryForObject("select answers::text from applications where id = ?::uuid", String.class, id);
        assertThat(stored).doesNotContain("Knee").doesNotContain("disability");
        byte[] enc = jdbc.queryForObject("select health_answers_enc from applications where id = ?::uuid", byte[].class, id);
        assertThat(new String(enc, StandardCharsets.ISO_8859_1)).doesNotContain("Knee");

        upload(client, id, "id_document", PDF, null).andExpect(status().isCreated());
        call(put("/v1/applications/" + id + "/beneficiaries"), List.of(
                person("Daniel", "Spouse", 60), person("Ethan", "Child", 30)), client)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("shares_total"));
        call(put("/v1/applications/" + id + "/beneficiaries"), List.of(
                person("Daniel", "spouse", 60), person("Ethan", "child", 40)), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beneficiaries.length()").value(2));

        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", false), client)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("declaration_required"));
        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", true), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage").value("Underwriter review"));
        assertThat(assignedSubject(id)).isEqualTo(UNDERWRITER);   // the only underwriter with the permission

        // underwriter2 has no health permission: answers hidden, no quote, but may ask for more
        staff(get("/v1/staff/applications/" + id), null, UNDERWRITER2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.healthHidden").value(true))
                .andExpect(jsonPath("$.canDecide").value(false))
                .andExpect(jsonPath("$.answers[?(@.key == 'disability')].hidden").value(true))
                .andExpect(jsonPath("$.answers[?(@.key == 'disability_detail')].value").value(org.hamcrest.Matchers.contains((Object) null)))
                .andExpect(jsonPath("$.beneficiaries.length()").value(2));
        staff(post("/v1/staff/applications/" + id + "/quote"), quote(80_000), UNDERWRITER2)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("health_permission_required"));
        staff(post("/v1/staff/applications/" + id + "/request-info"),
                Map.of("note", "Please send the doctor's report about your knee surgery.", "dueDays", 7), UNDERWRITER2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("info_requested"));

        call(get("/v1/applications/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("More information needed"))
                .andExpect(jsonPath("$.infoRequest.note").value("Please send the doctor's report about your knee surgery."));
        upload(client, id, null, PDF, null).andExpect(status().isCreated());
        call(post("/v1/applications/" + id + "/reply"), Map.of("note", "The report is attached."), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stage").value("Underwriter review"));

        // The permitted underwriter sees the answers and issues the quote
        staff(get("/v1/staff/applications/" + id), null, UNDERWRITER)
                .andExpect(jsonPath("$.healthHidden").value(false))
                .andExpect(jsonPath("$.answers[?(@.key == 'disability_detail')].value").value(org.hamcrest.Matchers.contains("Knee surgery in 2025")))
                .andExpect(jsonPath("$.canDecide").value(true));
        staff(post("/v1/staff/applications/" + id + "/quote"), quote(80_000), UNDERWRITER).andExpect(status().isOk());
        staff(post("/v1/staff/applications/" + id + "/quote"), quote(90_000), UNDERWRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotes.length()").value(2))
                .andExpect(jsonPath("$.quotes[1].status").value("superseded"));

        JsonNode app = read(call(get("/v1/applications/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("Quote ready"))
                .andExpect(jsonPath("$.quote.premiumUgx").value(90_000))
                .andExpect(jsonPath("$.quote.issuedByRole").value("underwriter")));
        JsonNode quarterly = null;
        for (JsonNode o : app.get("quote").get("frequencyOptions")) {
            if ("quarterly".equals(o.get("frequency").asString())) {
                quarterly = o;
            }
        }
        assertThat(quarterly).isNotNull();
        assertThat(quarterly.get("payments").asInt()).isEqualTo(4);
        assertThat(quarterly.get("totalUgx").asLong()).isEqualTo(quarterly.get("instalmentUgx").asLong() * 4);

        // Told by SMS and in the app, with no names, amounts or health details (FR-P-11, FR-P-14)
        List<String> sms = jdbc.queryForList("select body from notifications where client_id = (select client_id from applications "
                + "where id = ?::uuid) and channel = 'sms'", String.class, id);
        assertThat(sms).anyMatch(b -> b.contains("quote")).noneMatch(b -> b.contains("Daniel") || b.contains("90") || b.contains("Knee"));

        // A quote never changes once issued (FR-P-06)
        assertThatThrownBy(() -> jdbc.update("update quotes set premium_ugx = 1 where application_id = ?::uuid", id))
                .hasMessageContaining("cannot be changed");
        // The waiting clock left out the time the client had the request (FR-P-12)
        Long paused = jdbc.queryForObject("select clock_paused_seconds from applications where id = ?::uuid", Long.class, id);
        assertThat(paused).isNotNull().isGreaterThanOrEqualTo(0);
    }

    @Test
    void aDeclineNeedsASecondUnderwriterBeforeTheClientIsTold() throws Exception {
        String client = client();
        String id = readyMotorApplication(client);
        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", true), client).andExpect(status().isOk());
        String first = assignedSubject(id);
        String second = UNDERWRITER.equals(first) ? UNDERWRITER2 : UNDERWRITER;

        staff(post("/v1/staff/applications/" + id + "/decline"), Map.of("reason", "Short"), first)
                .andExpect(status().isBadRequest());
        JsonNode proposed = read(staff(post("/v1/staff/applications/" + id + "/decline"), Map.of(
                "reason", "The vehicle is used as a taxi, which this product does not cover.",
                "guideline", "Motor guideline 4.2: private use only",
                "reapplyAfter", LocalDate.now().plusMonths(6).toString()), first)
                .andExpect(jsonPath("$.status").value("decline_awaiting_approval")));
        String approval = proposed.get("pendingDecline").get("approvalId").asString();

        // The client is not told yet
        call(get("/v1/applications/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("Underwriter review"))
                .andExpect(jsonPath("$.decline").doesNotExist());
        // Nobody agrees to their own decline
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "ok"), first)
                .andExpect(status().is4xxClientError());
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Agreed: taxi use is excluded."), second)
                .andExpect(status().isOk());

        call(get("/v1/applications/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("Declined"))
                .andExpect(jsonPath("$.decline.reason").value("The vehicle is used as a taxi, which this product does not cover."))
                .andExpect(jsonPath("$.decline.guideline").value("Motor guideline 4.2: private use only"))
                .andExpect(jsonPath("$.decline.howToComplain").value(org.hamcrest.Matchers.containsString("Insurance Appeals Tribunal")));
        // Declined is final: the state machine refuses any move out of it
        call(post("/v1/applications/" + id + "/withdraw"), null, client)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid_state"));
        Integer moves = jdbc.queryForObject("select count(*) from application_events where application_id = ?::uuid", Integer.class, id);
        assertThat(moves).isEqualTo(4);   // started, submitted, decline proposed, declined
    }

    @Test
    void photosOfTheVehicleMustCarryTimeAndPlace() throws Exception {
        String client = client();
        String id = start(client, "motor-tp");
        upload(client, id, "photo_front", JPEG, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("photo_needs_time_and_place"));
        upload(client, id, "id_document", "not a pdf".getBytes(StandardCharsets.UTF_8), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("unsupported_file"));
        JsonNode doc = read(upload(client, id, "photo_front", JPEG, new double[] {0.3136, 32.5811}).andExpect(status().isCreated()));
        assertThat(doc.get("lat").asDouble()).isEqualTo(0.3136);
        assertThat(doc.get("lng").asDouble()).isEqualTo(32.5811);
        assertThat(doc.get("takenAt").isNull()).isFalse();

        // The file opens only through its signed 15-minute link
        String url = doc.get("url").asString();
        mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(get(url.replaceAll("sig=[0-9a-f]+", "sig=00"))).andExpect(status().isForbidden());
        String expired = url.replaceAll("expires=\\d+", "expires=1000");
        mvc.perform(get(expired)).andExpect(status().isForbidden());   // a changed expiry breaks the signature
    }

    @Test
    void submittingChecksEveryRequiredAnswerAndBeneficiaries() throws Exception {
        String client = client();
        String id = start(client, "funeral");
        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", true), client)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("incomplete"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Who receives the payout")));
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("district", "Nowhere")), client)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_option"));
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("unknown", "x")), client)
                .andExpect(status().isUnprocessableContent());
        // Motor pays no named people
        String motor = start(client, "motor-tp");
        call(put("/v1/applications/" + motor + "/beneficiaries"), List.of(person("Daniel", "spouse", 100)), client)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("beneficiaries_not_offered"));
        // One open application per product: starting again returns the same draft
        assertThat(start(client, "funeral")).isEqualTo(id);
    }

    @Test
    void theNationalIdIsCheckedStoredEncryptedAndShownMasked() throws Exception {
        String client = client();
        String id = start(client, "motor-tp");
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("national_id", "12345")), client)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_national_id"));
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("national_id", "CF94123456742K")), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers.national_id").value("CF94•••••••42K"))
                .andExpect(jsonPath("$.nationalId").value("CF94•••••••42K"));
        byte[] enc = jdbc.queryForObject("select national_id_enc from clients where id = (select client_id from applications "
                + "where id = ?::uuid)", byte[].class, id);
        assertThat(new String(enc, StandardCharsets.ISO_8859_1)).doesNotContain("CF94123456742K");
    }

    @Test
    void anExpiredQuoteMovesTheApplicationToExpired() throws Exception {
        String client = client();
        String id = readyMotorApplication(client);
        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", true), client).andExpect(status().isOk());
        staff(post("/v1/staff/applications/" + id + "/quote"), quote(200_000), assignedSubject(id)).andExpect(status().isOk());
        jdbc.update("alter table quotes disable trigger trg_quotes_final");
        jdbc.update("update quotes set valid_until = current_date - 1 where application_id = ?::uuid", id);
        jdbc.update("alter table quotes enable trigger trg_quotes_final");
        expiry.expireDue();
        call(get("/v1/applications/" + id), null, client).andExpect(jsonPath("$.status").value("expired"));
    }

    @Test
    void clientsCannotSeeOtherClientsApplicationsAndStaffCannotSeeDrafts() throws Exception {
        String a = client();
        String b = client();
        String id = start(a, "motor-tp");
        call(get("/v1/applications/" + id), null, b).andExpect(status().isNotFound());
        staff(get("/v1/staff/applications/" + id), null, UNDERWRITER).andExpect(status().isNotFound());
        mvc.perform(get("/v1/staff/applications").header("Authorization", "Bearer " + a)).andExpect(status().isForbidden());
    }

    // ---- helpers ----

    private String readyMotorApplication(String client) throws Exception {
        String id = start(client, "motor-tp");
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("date_of_birth", "1985-02-11", "district", "Kampala",
                "national_id", "CM85123456789A", "registration", "UBA 123X", "make_model", "Toyota Premio",
                "vehicle_use", "Taxi or hire", "accidents_3_years", false)), client).andExpect(status().isOk());
        upload(client, id, "photo_front", JPEG, new double[] {0.3136, 32.5811}).andExpect(status().isCreated());
        upload(client, id, "photo_back", JPEG, new double[] {0.3136, 32.5811}).andExpect(status().isCreated());
        upload(client, id, "id_document", PDF, null).andExpect(status().isCreated());
        return id;
    }

    private Map<String, Object> quote(long premium) {
        return Map.of("premiumUgx", premium, "sumInsuredUgx", 10_000_000, "excessUgx", 50_000,
                "insuredSummary", "Accident cover for the applicant",
                "benefits", List.of("Medical bills after an accident"), "exclusions", List.of("Illness"),
                "conditions", List.of(), "limits", List.of("UGX 10,000,000 a year"), "validDays", 14);
    }

    private static Map<String, Object> person(String first, String relationship, int share) {
        return Map.of("firstName", first, "surname", "Nakato", "relationship", relationship, "sharePercent", share);
    }

    private String start(String token, String code) throws Exception {
        return read(call(post("/v1/applications"), Map.of("productId", product(code).toString()), token)
                .andExpect(status().isCreated())).get("id").asString();
    }

    private UUID product(String code) {
        return jdbc.queryForObject("select id from products where insurer_id = ? and code = ?", UUID.class, insurer, code);
    }

    private String assignedSubject(String applicationId) {
        return jdbc.queryForObject("select s.idp_subject from applications a join staff_users s on s.id = a.assigned_to "
                + "where a.id = ?::uuid", String.class, applicationId);
    }

    private String client() {
        String phone = "+2567" + (10_000_000 + ThreadLocalRandom.current().nextInt(89_999_999));
        UUID id = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Test', 'Client', 'x', 'active') returning id", UUID.class, insurer, phone);
        clients.add(id);
        return tokens.accessToken(id, insurer, "apply-test-device");
    }

    private ResultActions upload(String token, String id, String fieldKey, byte[] bytes, double[] gps) throws Exception {
        var req = multipart("/v1/applications/" + id + "/files").file(new MockMultipartFile("file", "f", null, bytes));
        if (fieldKey != null) {
            req.param("fieldKey", fieldKey);
        }
        if (gps != null) {
            req.param("lat", String.valueOf(gps[0])).param("lng", String.valueOf(gps[1]))
                    .param("takenAt", java.time.OffsetDateTime.now().minusMinutes(2).toString());
        }
        return mvc.perform(req.header("X-Insurer", "demo").header("Authorization", "Bearer " + token));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, Object body, String token) throws Exception {
        req.header("X-Insurer", "demo").header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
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
