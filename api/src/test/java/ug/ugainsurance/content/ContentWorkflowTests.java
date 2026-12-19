package ug.ugainsurance.content;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.staff.StaffSignInService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static ug.ugainsurance.StaffAuth.ADMINISTRATOR;
import static ug.ugainsurance.StaffAuth.COMPLIANCE_OFFICER;
import static ug.ugainsurance.StaffAuth.CONTENT_EDITOR;
import static ug.ugainsurance.StaffAuth.as;

/**
 * The content workflow (SRS FR-S-04, FR-S-08; SDD 3.2.1) through the staff endpoints, as the
 * seeded content editor and compliance officer. Each test rolls back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ContentWorkflowTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    StaffSignInService signIn;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void theSeededMotorProductIsLive() throws Exception {
        mvc.perform(get("/v1/staff/products").with(as(signIn, ADMINISTRATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'motor-tp')].live.versionNo").value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[?(@.code == 'motor-tp')].paymentFrequencies[0]").value("yearly"));
    }

    @Test
    void writeSubmitResolveFlagsAndPublish() throws Exception {
        String productId = newProduct();
        JsonNode draft = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR).andExpect(status().isCreated()));
        String v = draft.get("id").asString();
        assertThat(draft.get("versionNo").asInt()).isEqualTo(1);

        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(goodCards())), CONTENT_EDITOR)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(8))
                .andExpect(jsonPath("$.checks").value(3));
        meta(v);

        JsonNode submitted = body(perform(post("/v1/staff/versions/" + v + "/submit"), CONTENT_EDITOR).andExpect(status().isOk()));
        assertThat(submitted.get("status").asString()).isEqualTo("in_review");
        List<String> terms = new ArrayList<>();
        submitted.get("flags").forEach(f -> terms.add(f.get("term").asString()));
        assertThat(terms).contains("vehicle");

        // Not before the plain-language review, not while a flag is open, and never by the editor
        perform(post("/v1/staff/versions/" + v + "/approve"), COMPLIANCE_OFFICER)
                .andExpect(status().isUnprocessableContent());
        perform(post("/v1/staff/versions/" + v + "/plain-language-review").content("{\"done\": true}"), CONTENT_EDITOR)
                .andExpect(status().isForbidden());
        perform(post("/v1/staff/versions/" + v + "/plain-language-review").content("{\"done\": true}"), COMPLIANCE_OFFICER)
                .andExpect(jsonPath("$.checklist[?(@.key == 'plain_language')].ok").value(true));
        perform(post("/v1/staff/versions/" + v + "/approve"), COMPLIANCE_OFFICER)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("flags_resolved"));
        perform(post("/v1/staff/versions/" + v + "/approve"), CONTENT_EDITOR).andExpect(status().isForbidden());

        for (JsonNode f : submitted.get("flags")) {
            perform(post("/v1/staff/versions/" + v + "/flags/" + f.get("id").asString() + "/resolve")
                    .content("{\"resolution\": \"keep_not_covered\", \"note\": \"Own vehicle is excluded\"}"), COMPLIANCE_OFFICER)
                    .andExpect(status().isOk());
        }
        perform(post("/v1/staff/versions/" + v + "/approve"), COMPLIANCE_OFFICER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("published"))
                .andExpect(jsonPath("$.approvedBy.role").value("compliance_officer"));

        // Published is frozen: the API refuses edits, and so does the database
        perform(put("/v1/staff/versions/" + v + "/cards").content("[]"), CONTENT_EDITOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not_a_draft"));
        jdbc.execute("savepoint frozen_check");
        assertThatThrownBy(() -> jdbc.update("update cards set title = 'changed' where version_id = ?::uuid", v))
                .hasMessageContaining("cannot be edited");
        jdbc.execute("rollback to savepoint frozen_check");

        // A new draft copies the cards; publishing it retires version 1
        JsonNode v2 = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR).andExpect(status().isCreated()));
        assertThat(v2.get("versionNo").asInt()).isEqualTo(2);
        assertThat(v2.get("cards").size()).isEqualTo(8);
        String id2 = v2.get("id").asString();
        perform(post("/v1/staff/versions/" + id2 + "/submit"), CONTENT_EDITOR).andExpect(status().isOk());
        perform(post("/v1/staff/versions/" + id2 + "/plain-language-review").content("{\"done\": true}"), COMPLIANCE_OFFICER)
                .andExpect(status().isOk());
        JsonNode review = body(perform(get("/v1/staff/versions/" + id2), COMPLIANCE_OFFICER));
        for (JsonNode f : review.get("flags")) {
            perform(post("/v1/staff/versions/" + id2 + "/flags/" + f.get("id").asString() + "/resolve")
                    .content("{\"resolution\": \"keep_covered\"}"), COMPLIANCE_OFFICER).andExpect(status().isOk());
        }
        perform(post("/v1/staff/versions/" + id2 + "/approve"), COMPLIANCE_OFFICER).andExpect(jsonPath("$.status").value("published"));
        String first = jdbc.queryForObject("select status from content_versions where id = ?::uuid", String.class, v);
        assertThat(first).isEqualTo("retired");
    }

    @Test
    void anIncompleteDraftCannotBeSubmitted() throws Exception {
        String productId = newProduct();
        String v = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)).get("id").asString();
        List<Map<String, Object>> cards = goodCards().subList(0, 3);
        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(cards)), CONTENT_EDITOR).andExpect(status().isOk());
        perform(post("/v1/staff/versions/" + v + "/submit"), CONTENT_EDITOR)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("checklist_incomplete"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Missing")));
    }

    @Test
    void wordingAndThreePointsAreNeededToSubmit() throws Exception {
        String productId = newProduct();
        String v = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)).get("id").asString();
        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(goodCards())), CONTENT_EDITOR);
        perform(post("/v1/staff/versions/" + v + "/submit"), CONTENT_EDITOR)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Full policy wording")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Three points")));
    }

    @Test
    void aRightsCardMustNameTheInsurerTheIraAndTheTribunal() throws Exception {
        String productId = newProduct();
        String v = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)).get("id").asString();
        List<Map<String, Object>> cards = new ArrayList<>(goodCards());
        cards.set(7, card("rights", "If you disagree", "Appeal to the Insurance Appeals Tribunal.", null, false, null));
        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(cards)), CONTENT_EDITOR)
                .andExpect(jsonPath("$.checklist[?(@.key == 'rights')].ok").value(false));
    }

    @Test
    void aLiveProductChangesOnlyWithComplianceApproval() throws Exception {
        String motor = jdbc.queryForObject("select id::text from products where code = 'motor-tp'", String.class);
        Map<String, Object> change = new HashMap<>(Map.of("name", "Motor Third Party", "summary", "Cover the law requires for any vehicle",
                "category", "motor", "businessClass", "general", "claimNoticeDays", 30,
                "paymentFrequencies", List.of("quarterly", "yearly")));
        perform(put("/v1/staff/products/" + motor).content(json.writeValueAsString(change)), ADMINISTRATOR)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("reason"));
        change.put("reason", "Add quarterly payments");
        perform(put("/v1/staff/products/" + motor).content(json.writeValueAsString(change)), ADMINISTRATOR)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentFrequencies.length()").value(1))
                .andExpect(jsonPath("$.pendingChange.status").value("pending_approval"));

        JsonNode waiting = body(perform(get("/v1/staff/approvals?view=waiting"), COMPLIANCE_OFFICER));
        String approvalId = null;
        for (JsonNode a : waiting) {
            if (a.get("action").asString().equals("config_publish")) approvalId = a.get("id").asString();
        }
        assertThat(approvalId).isNotNull();
        perform(post("/v1/staff/approvals/" + approvalId + "/approve").content("{}"), ADMINISTRATOR).andExpect(status().isForbidden());
        perform(post("/v1/staff/approvals/" + approvalId + "/approve").content("{}"), COMPLIANCE_OFFICER).andExpect(status().isOk());
        perform(get("/v1/staff/products"), ADMINISTRATOR)
                .andExpect(jsonPath("$[?(@.code == 'motor-tp')].paymentFrequencies.length()").value(2));
        String status = jdbc.queryForObject("select status from config_version where entity_id = ?::uuid order by version desc limit 1",
                String.class, motor);
        assertThat(status).isEqualTo("published");
    }

    @Test
    void aProductWithNoContentYetChangesAtOnce() throws Exception {
        String productId = newProduct();
        Map<String, Object> change = Map.of("name", "Renamed", "category", "motor", "businessClass", "general",
                "claimNoticeDays", 30, "paymentFrequencies", List.of("monthly"));
        perform(put("/v1/staff/products/" + productId).content(json.writeValueAsString(change)), ADMINISTRATOR)
                .andExpect(jsonPath("$.name").value("Renamed")).andExpect(jsonPath("$.pendingChange").doesNotExist());
    }

    @Test
    void cardsLongerThan60WordsAreRefused() throws Exception {
        String productId = newProduct();
        String v = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)).get("id").asString();
        Map<String, Object> card = card("general", "Too long", "word ".repeat(61), null, false, null);
        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(List.of(card))), CONTENT_EDITOR)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("too_many_words"));
    }

    @Test
    void complianceCanSendAVersionBackWithANote() throws Exception {
        String productId = newProduct();
        String v = body(perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)).get("id").asString();
        perform(put("/v1/staff/versions/" + v + "/cards").content(json.writeValueAsString(goodCards())), CONTENT_EDITOR);
        meta(v);
        perform(post("/v1/staff/versions/" + v + "/submit"), CONTENT_EDITOR).andExpect(status().isOk());
        perform(post("/v1/staff/versions/" + v + "/send-back").content("{\"note\": \"Say which vehicles\"}"), COMPLIANCE_OFFICER)
                .andExpect(jsonPath("$.status").value("draft"))
                .andExpect(jsonPath("$.reviewNote").value("Say which vehicles"))
                .andExpect(jsonPath("$.sentBackBy.role").value("compliance_officer"));
        perform(post("/v1/staff/versions/" + v + "/submit"), CONTENT_EDITOR).andExpect(jsonPath("$.status").value("in_review"));
    }

    @Test
    void rolesAreEnforced() throws Exception {
        String productId = newProduct();
        perform(post("/v1/staff/products/" + productId + "/versions"), COMPLIANCE_OFFICER)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("role_not_allowed"));
        perform(post("/v1/staff/products").content(json.writeValueAsString(Map.of("code", "x", "name", "X",
                "category", "motor", "businessClass", "general"))), COMPLIANCE_OFFICER)
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyOneVersionIsWorkedOnAtATime() throws Exception {
        String productId = newProduct();
        perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR).andExpect(status().isCreated());
        perform(post("/v1/staff/products/" + productId + "/versions"), CONTENT_EDITOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("draft_exists"));
    }

    @Test
    void conflictFinderMatchesPluralsAndSkipsCommonWords() {
        assertThat(ConflictFinder.terms("Chemotherapy sessions and the policy limits")).containsKeys("chemotherapy", "session")
                .doesNotContainKeys("policy", "limit");
        assertThat(ConflictFinder.terms("Injuries to passengers")).containsKeys("injury", "passenger");
    }

    // ---- helpers ----

    private String newProduct() throws Exception {
        Map<String, Object> p = Map.of("code", "test-" + System.nanoTime(), "name", "Test Motor", "summary", "For tests",
                "category", "motor", "businessClass", "general", "claimNoticeDays", 30, "paymentFrequencies", List.of("yearly"));
        return body(perform(post("/v1/staff/products").content(json.writeValueAsString(p)), ADMINISTRATOR)
                .andExpect(status().isCreated())).get("id").asString();
    }

    private void meta(String v) throws Exception {
        perform(put("/v1/staff/versions/" + v).content(json.writeValueAsString(Map.of("title", "Test Motor",
                "policyWording", "Full wording for tests.", "threePoints", List.of("One", "Two", "Three")))), CONTENT_EDITOR)
                .andExpect(status().isOk());
    }

    private ResultActions perform(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String who) throws Exception {
        return mvc.perform(req.contentType(MediaType.APPLICATION_JSON).with(as(signIn, who)));
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static List<Map<String, Object>> goodCards() {
        return List.of(
                card("general", "What this cover is", "The cover the law requires for every vehicle.", null, false, null),
                card("covered", "What is covered", "Injury to other people caused by your vehicle.", "Section 1", true,
                        check("Is a pedestrian's treatment paid?", List.of("Yes", "No"), 0)),
                card("not_covered", "What is not covered", "Damage to your own vehicle.", "Section 2", true,
                        check("Are your own repairs paid?", List.of("Yes", "No"), 1)),
                card("limit", "The most it pays", "Up to the amount on your certificate.", "Section 3", false, null),
                card("waiting_period", "When cover starts", "No waiting period.", "Section 4", false, null),
                card("excess", "Excess", "There is no excess.", "Section 5", false, null),
                card("how_to_claim", "How to claim", "Tell the police within 24 hours.", "Section 6", true,
                        check("When must the police hear of it?", List.of("Within 24 hours", "Within 30 days"), 0)),
                card("rights", "If you disagree", "Ask the insurer to review it, complain to the IRA, then appeal to the Insurance Appeals Tribunal.", null, false, null));
    }

    private static Map<String, Object> card(String type, String title, String body, String clause, boolean critical, Map<String, Object> check) {
        Map<String, Object> c = new HashMap<>(Map.of("type", type, "title", title, "body", body, "critical", critical, "keyFact", true));
        if (clause != null) c.put("clauseRef", clause);
        if (check != null) c.put("check", check);
        return c;
    }

    private static Map<String, Object> check(String q, List<String> options, int right) {
        return Map.of("question", q, "options", options, "correctIndex", right, "explanation", "Because the policy says so.");
    }
}
