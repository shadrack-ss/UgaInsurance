package ug.ugainsurance.journey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.as;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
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
import ug.ugainsurance.StaffAuth;
import ug.ugainsurance.notifications.sms.MockSmsGateway;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * The whole demo in one test (UC-01 to UC-07): a person reads Funeral Cover and checks they understood it, applies,
 * an underwriter quotes, the client signs by SMS code and pays by mobile money, reports a claim, an officer assesses
 * and approves it, the client follows it, and it is paid. Each step is made through the same HTTP calls the phone and
 * the dashboard make, so a break anywhere in the journey shows here. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class FullJourneyTests {

    static final byte[] PDF = "%PDF-1.4\n% demo document\n".getBytes(StandardCharsets.US_ASCII);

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
    MockSmsGateway outbox;

    UUID insurer;
    final List<UUID> clients = new ArrayList<>();
    final List<String> phones = new ArrayList<>();

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
    }

    @AfterEach
    void cleanUp() {
        for (UUID c : clients) {
            List<UUID> claimIds = jdbc.queryForList("select id from claims where client_id = ?", UUID.class, c);
            for (UUID k : claimIds) {
                jdbc.update("delete from approval where entity = 'claims' and entity_id = ?", k);
                jdbc.update("alter table claim_events disable trigger claim_events_append_only");
                jdbc.update("delete from claim_events where claim_id = ?", k);
                jdbc.update("alter table claim_events enable trigger claim_events_append_only");
                jdbc.update("delete from messages where claim_id = ?", k);
                jdbc.update("delete from claim_findings where claim_id = ?", k);
                List<UUID> files = jdbc.queryForList("select file_id from claim_documents where claim_id = ?", UUID.class, k);
                jdbc.update("delete from claim_documents where claim_id = ?", k);
                files.forEach(f -> jdbc.update("delete from files where id = ?", f));
            }
            jdbc.update("delete from reading_progress where client_id = ?", c);
            jdbc.update("delete from claims where client_id = ?", c);
            List<UUID> apps = jdbc.queryForList("select id from applications where client_id = ?", UUID.class, c);
            List<UUID> policies = jdbc.queryForList("select id from policies where client_id = ?", UUID.class, c);
            jdbc.update("delete from payments where client_id = ?", c);
            policies.forEach(p -> jdbc.update("delete from payment_schedule where policy_id = ?", p));
            jdbc.update("delete from policies where client_id = ?", c);
            jdbc.update("alter table signing_record disable trigger trg_signing_record_no_delete");
            apps.forEach(a -> jdbc.update("delete from signing_record where application_id = ?", a));
            jdbc.update("alter table signing_record enable trigger trg_signing_record_no_delete");
            jdbc.update("delete from confirmations where confirmed_by = ?", c);
            for (UUID a : apps) {
                jdbc.update("alter table application_events disable trigger trg_application_events_insert_only");
                jdbc.update("delete from application_events where application_id = ?", a);
                jdbc.update("alter table application_events enable trigger trg_application_events_insert_only");
                jdbc.update("alter table quotes disable trigger trg_quotes_no_delete");
                jdbc.update("update quotes set superseded_by = null where application_id = ?", a);
                jdbc.update("delete from quotes where application_id = ?", a);
                jdbc.update("alter table quotes enable trigger trg_quotes_no_delete");
                jdbc.update("alter table beneficiaries disable trigger trg_beneficiaries_frozen");
                jdbc.update("delete from beneficiaries where application_id = ?", a);
                jdbc.update("alter table beneficiaries enable trigger trg_beneficiaries_frozen");
                List<UUID> files = jdbc.queryForList("select file_id from application_documents where application_id = ?", UUID.class, a);
                jdbc.update("delete from application_documents where application_id = ?", a);
                files.forEach(f -> jdbc.update("delete from files where id = ?", f));
            }
            jdbc.update("delete from applications where client_id = ?", c);
            jdbc.update("delete from notifications where client_id = ?", c);
            jdbc.update("delete from clients where id = ?", c);
        }
    }

    @Test
    void aClientGoesFromReadingToAPaidClaim() throws Exception {
        String client = client();

        // UC-01 Understand a policy: read every key card and get the checks right first time
        UUID product = jdbc.queryForObject("select id from products where insurer_id = ? and code = 'funeral'", UUID.class, insurer);
        JsonNode content = read(mvc.perform(get("/v1/products/" + product + "/content").header("X-Insurer", "demo")).andExpect(status().isOk()));
        String version = content.get("versionId").asString();
        List<String> viewed = new ArrayList<>();
        List<Map<String, Object>> answers = new ArrayList<>();
        for (JsonNode card : content.get("cards")) {
            viewed.add(card.get("id").asString());
            if (card.hasNonNull("check")) {
                answers.add(Map.of("checkId", card.get("check").get("id").asString(), "option", card.get("check").get("correctIndex") == null
                        ? 0 : card.get("check").get("correctIndex").asInt()));
            }
        }
        JsonNode reading = read(call(put("/v1/reading/" + version), Map.of("viewed", viewed, "lastCardId", viewed.get(viewed.size() - 1),
                "answers", answers), client).andExpect(status().isOk()));
        assertThat(reading.get("readPercent").asInt()).isEqualTo(100);

        // UC-02 Apply, and UC-06 the underwriter sees what the client read, then quotes
        String id = quotedFuneral(client);
        String underwriter = jdbc.queryForObject("select s.idp_subject from applications a join staff_users s on s.id = a.assigned_to "
                + "where a.id = ?::uuid", String.class, id);
        staff(get("/v1/staff/applications/" + id), null, underwriter).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("quoted")).andExpect(jsonPath("$.reading.readPercent").value(100));

        // UC-03 Accept the quote, sign with the SMS code, pay by mobile money
        call(get("/v1/applications/" + id + "/summary"), null, client).andExpect(status().isOk());
        confirm(client, id, "monthly");
        String code = sendCode(client, id);
        String policy = read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client).andExpect(status().isOk()))
                .get("policy").get("id").asString();
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        answer(pay.get("reference").asString(), "approve");
        call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("active"));

        // FR-S-15 The finance officer finds the policy in the list of active ones; other states are checked too
        staff(get("/v1/staff/policies?status=active"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + policy + "')].status").value("active"));
        staff(get("/v1/staff/policies?status=nonsense"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isBadRequest());
        staff(get("/v1/staff/policies?status=active"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isForbidden());

        // UC-04 Report a claim
        String when = java.time.LocalDate.now().minusDays(2).toString();
        call(get("/v1/policies/" + policy + "/claim-guide?incidentDate=" + when), null, client)
                .andExpect(jsonPath("$.late").value(false)).andExpect(jsonPath("$.types[0].checklist[0].required").value(true));
        String claim = read(call(post("/v1/claims"), Map.of("clientDraftId", "journey-draft-001", "policyId", policy, "type", "death_of_insured",
                "incidentAt", OffsetDateTime.now().minusDays(2).toString(),
                "description", "My father passed away at home and the funeral was held in Wakiso.", "amountClaimedUgx", 3_000_000), client)
                .andExpect(status().isCreated())).get("id").asString();
        upload(client, claim, "death", null).andExpect(status().isCreated());
        upload(client, claim, "id", null).andExpect(status().isCreated());

        // UC-07 The claims officer assesses and approves, and UC-05 the client follows it
        staff(post("/v1/staff/claims/" + claim + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        call(get("/v1/claims/" + claim), null, client).andExpect(jsonPath("$.stage").value("Being assessed"));
        staff(post("/v1/staff/claims/" + claim + "/messages"), Map.of("body", "We have your documents and are assessing the claim."),
                StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        call(get("/v1/claims/" + claim), null, client).andExpect(jsonPath("$.messages.length()").value(1));
        staff(post("/v1/staff/claims/" + claim + "/approve"), Map.of("lossUgx", 1_500_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"));
        call(get("/v1/claims/" + claim), null, client).andExpect(jsonPath("$.decision.outcome").value("approved"))
                .andExpect(jsonPath("$.decision.amountApprovedUgx").value(1_500_000));
        staff(post("/v1/staff/claims/" + claim + "/mark-paid"), Map.of("reference", "MP-JOURNEY-1"), StaffAuth.CLAIMS_MANAGER).andExpect(status().isOk());
        call(get("/v1/claims/" + claim), null, client).andExpect(jsonPath("$.decision.outcome").value("paid"));

        // Messages told the client each step happened, and none carried an amount, a name or a claim detail (FR-N-04)
        List<String> sms = jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms'", String.class, clients.get(0));
        assertThat(sms).isNotEmpty().noneMatch(b -> b.contains("1,500,000") || b.contains("3,000,000") || b.contains("Wakiso"));
    }

    private ResultActions upload(String client, String claim, String requirementKey, String kind) throws Exception {
        var req = multipart("/v1/claims/" + claim + "/files").file(new MockMultipartFile("file", "f", null, PDF))
                .header("X-Insurer", "demo").header("Authorization", "Bearer " + client);
        if (requirementKey != null) {
            req.param("requirementKey", requirementKey);
        }
        if (kind != null) {
            req.param("kind", kind);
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

    /** A Funeral Cover application with two beneficiaries, quoted by its underwriter at UGX 24,000 a year. */
    private String quotedFuneral(String client) throws Exception {
        UUID product = jdbc.queryForObject("select id from products where insurer_id = ? and code = 'funeral'", UUID.class, insurer);
        String id = read(call(post("/v1/applications"), Map.of("productId", product.toString()), client)
                .andExpect(status().isCreated())).get("id").asString();
        call(patch("/v1/applications/" + id), Map.of("answers", Map.of("date_of_birth", "1980-03-14", "district", "Wakiso",
                "serious_illness", false)), client).andExpect(status().isOk());
        mvc.perform(multipart("/v1/applications/" + id + "/files").file(new MockMultipartFile("file", "f", null, PDF))
                .param("fieldKey", "id_document").header("X-Insurer", "demo").header("Authorization", "Bearer " + client))
                .andExpect(status().isCreated());
        call(put("/v1/applications/" + id + "/beneficiaries"), List.of(person("Daniel", "spouse", 60), person("Ethan", "child", 40)), client)
                .andExpect(status().isOk());
        call(post("/v1/applications/" + id + "/submit"), Map.of("declaration", true), client).andExpect(status().isOk());
        String underwriter = jdbc.queryForObject("select s.idp_subject from applications a join staff_users s on s.id = a.assigned_to "
                + "where a.id = ?::uuid", String.class, id);
        Map<String, Object> quote = Map.of("premiumUgx", 24_000, "sumInsuredUgx", 3_000_000, "excessUgx", 0,
                "insuredSummary", "Funeral cover for the applicant", "benefits", List.of("UGX 3,000,000 lump sum"),
                "exclusions", List.of("Death from illness in the first 6 months"), "conditions", List.of(),
                "limits", List.of(), "validDays", 14);
        mvc.perform(post("/v1/staff/applications/" + id + "/quote").header("X-Insurer", "demo").with(as(signIn, underwriter))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(quote))).andExpect(status().isOk());
        return id;
    }

    private void confirm(String client, String id, String frequency) throws Exception {
        call(post("/v1/applications/" + id + "/confirm"), Map.of("frequency", frequency, "accepted", true), client)
                .andExpect(status().isOk());
    }

    /** Asks for a code and reads it from the mock SMS outbox. */
    private String sendCode(String client, String id) throws Exception {
        call(post("/v1/applications/" + id + "/signing-code"), null, client).andExpect(status().isOk())
                .andExpect(jsonPath("$.signing.triesLeft").value(3));
        String phone = phones.get(phoneIndex(client));
        String text = outbox.outbox().stream().filter(s -> s.msisdn().endsWith(phone.substring(4)))
                .filter(s -> s.message().contains("signing code")).findFirst().orElseThrow().message();
        assertThat(text).doesNotContain("24,000").doesNotContain("Daniel");
        return text.replaceAll(".*signing code is (\\d{6}).*", "$1");
    }

    private final Map<String, Integer> tokenToIndex = new java.util.HashMap<>();

    private int phoneIndex(String token) {
        return tokenToIndex.get(token);
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    private ResultActions answer(String reference, String answer) throws Exception {
        return mvc.perform(post("/dev/mobile-money/" + reference).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("answer", answer)))).andExpect(status().isOk());
    }

    private static Map<String, Object> person(String first, String relationship, int share) {
        return Map.of("firstName", first, "surname", "Nakato", "relationship", relationship, "sharePercent", share);
    }

    /** A client on MTN (+25677…), so paying with their own number on MTN works. */
    private String client() {
        String phone = "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999));
        UUID id = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Test', 'Client', 'x', 'active') returning id", UUID.class, insurer, phone);
        clients.add(id);
        phones.add(phone);
        String token = tokens.accessToken(id, insurer, "pay-test-device");
        tokenToIndex.put(token, phones.size() - 1);
        return token;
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
