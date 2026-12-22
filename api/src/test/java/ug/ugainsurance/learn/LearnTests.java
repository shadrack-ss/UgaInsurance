package ug.ugainsurance.learn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.security.ClientTokens;

/**
 * Learn on the phone (FR-A-02, FR-L-01 to FR-L-09, FR-L-13, SDD 3.2.1 and 3.5) through real HTTP
 * requests against the dev seed's Personal Accident cards: 8 key-fact cards, 1 optional card,
 * 3 checks. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest
class LearnTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ClientTokens tokens;

    @Autowired
    ReadingAnalytics analytics;

    UUID insurer;
    UUID productId;
    final List<UUID> clients = new ArrayList<>();
    final String deviceId = UUID.randomUUID().toString();

    @BeforeEach
    void seed() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        productId = jdbc.queryForObject("select id from products where insurer_id = ? and code = 'personal-accident'",
                UUID.class, insurer);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from card_view_events where device_random_id = ?", deviceId);
        for (UUID c : clients) {
            jdbc.update("delete from reading_progress where client_id = ?", c);
            jdbc.update("delete from consent where client_id = ?", c);
            jdbc.update("delete from clients where id = ?", c);
        }
    }

    // ---- browsing without an account ----

    @Test
    void anyoneCanBrowseProductsByCategoryWithoutAnAccount() throws Exception {
        JsonNode list = read(mvc.perform(get("/v1/products").header("X-Insurer", "demo")).andExpect(status().isOk()));
        List<String> codes = new ArrayList<>();
        list.forEach(p -> codes.add(p.get("code").asString()));
        assertThat(codes).contains("motor-tp", "personal-accident");
        JsonNode pa = find(list, "personal-accident");
        assertThat(pa.get("category").asString()).isEqualTo("personal_accident");
        assertThat(pa.get("businessClass").asString()).isEqualTo("general");
        assertThat(pa.get("keyFactCards").asInt()).isEqualTo(8);
        assertThat(pa.get("checks").asInt()).isEqualTo(3);

        JsonNode motorOnly = read(mvc.perform(get("/v1/products?category=motor").header("X-Insurer", "demo")));
        motorOnly.forEach(p -> assertThat(p.get("category").asString()).isEqualTo("motor"));
    }

    @Test
    void cardsComeWithTheirClausesChecksAndThreePoints() throws Exception {
        JsonNode content = content();
        JsonNode cards = content.get("cards");
        assertThat(cards.size()).isEqualTo(9);
        assertThat(content.get("threePoints").size()).isEqualTo(3);
        assertThat(content.get("hasPolicyWording").asBoolean()).isTrue();
        assertThat(content.get("currentVersionId").asString()).isEqualTo(content.get("versionId").asString());
        JsonNode covered = cards.get(1);
        assertThat(covered.get("type").asString()).isEqualTo("covered");
        assertThat(covered.get("clauseRef").asString()).isEqualTo("Section 1");
        assertThat(covered.get("check").get("options").size()).isEqualTo(2);
        assertThat(covered.get("check").get("explanation").asString()).isNotBlank();
        assertThat(cards.get(8).get("keyFact").asBoolean()).isFalse();
        assertThat(cards.get(7).get("type").asString()).isEqualTo("rights");

        mvc.perform(get("/v1/versions/" + content.get("versionId").asString() + "/wording").header("X-Insurer", "demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").isNotEmpty());
    }

    @Test
    void termsInTheCardsComeWithTheirGlossaryEntries() throws Exception {
        JsonNode glossary = content().get("glossary");
        JsonNode excess = null;
        java.util.Set<String> terms = new java.util.HashSet<>();
        for (JsonNode g : glossary) {
            terms.add(g.get("term").asString());
            if ("excess".equals(g.get("term").asString())) {
                excess = g;
            }
        }
        assertThat(excess).isNotNull();
        assertThat(excess.get("definition").asString()).contains("pay yourself");
        assertThat(excess.get("example").asString()).contains("UGX 50,000");   // this product's own example
        assertThat(excess.get("cardPosition").asInt()).isEqualTo(6);           // "More on card 6"
        assertThat(excess.get("alsoCalled").asString()).isEqualTo("a deductible");
        assertThat(terms).contains("Insurance Regulatory Authority").doesNotContain("lump sum");   // only terms the cards use

        JsonNode all = read(mvc.perform(get("/v1/glossary").header("X-Insurer", "demo")).andExpect(status().isOk()));
        assertThat(all.size()).isGreaterThanOrEqualTo(10);
    }

    @Test
    void aProductNotYetTranslatedShowsInEnglish() throws Exception {
        mvc.perform(get("/v1/products/" + productId + "/content?lang=lg").header("X-Insurer", "demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("en"));
        mvc.perform(get("/v1/products/" + productId + "/content?lang=fr").header("X-Insurer", "demo"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("unknown_language"));
    }

    @Test
    void draftsAreNeverShownToClients() throws Exception {
        UUID editor = jdbc.queryForObject("select id from staff_users where email = 'content.editor@demo.ugainsurance.test'", UUID.class);
        UUID draft = jdbc.queryForObject("insert into content_versions (insurer_id, product_id, language, version_no, title, created_by) "
                + "values (?, ?, 'sw', 1, 'Rasimu', ?) returning id", UUID.class, insurer, productId, editor);
        try {
            mvc.perform(get("/v1/versions/" + draft).header("X-Insurer", "demo"))
                    .andExpect(status().isNotFound());
            // Swahili has only a draft, so readers get the published English version
            mvc.perform(get("/v1/products/" + productId + "/content?lang=sw").header("X-Insurer", "demo"))
                    .andExpect(jsonPath("$.language").value("en"));
        } finally {
            jdbc.update("delete from content_versions where id = ?", draft);
        }
    }

    @Test
    void anAnonymousAnswerIsMarkedAndExplainedButNotKept() throws Exception {
        JsonNode content = content();
        JsonNode check = content.get("cards").get(2).get("check");   // malaria: answer 1 (No)
        String path = "/v1/reading/" + content.get("versionId").asString() + "/checks/" + check.get("id").asString();
        mvc.perform(json(post(path), Map.of("option", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.correctIndex").value(1))
                .andExpect(jsonPath("$.explanation").value(check.get("explanation").asString()))
                .andExpect(jsonPath("$.firstTry").value(false));
        mvc.perform(json(post(path), Map.of("option", 7)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_option"));
    }

    // ---- reading as a client ----

    @Test
    void readCountsKeyFactCardsOnlyAndUnderstoodCountsFirstTries() throws Exception {
        String token = client();
        JsonNode content = content();
        String version = content.get("versionId").asString();
        JsonNode cards = content.get("cards");
        List<String> viewed = List.of(id(cards, 0), id(cards, 1), id(cards, 2), id(cards, 8));
        String checkCovered = cards.get(1).get("check").get("id").asString();   // right answer 0
        String checkMalaria = cards.get(2).get("check").get("id").asString();   // right answer 1

        JsonNode p = read(mvc.perform(json(put("/v1/reading/" + version), Map.of(
                "viewed", viewed, "lastCardId", id(cards, 2),
                "answers", List.of(Map.of("checkId", checkCovered, "option", 0))), token)).andExpect(status().isOk()));
        assertThat(p.get("keyFactCards").asInt()).isEqualTo(8);
        assertThat(p.get("keyFactsRead").asInt()).isEqualTo(3);          // the optional card does not count
        assertThat(p.get("readPercent").asInt()).isEqualTo(37);          // 3 of 8, rounded down
        assertThat(p.get("understood").asInt()).isEqualTo(1);
        assertThat(p.get("checks").asInt()).isEqualTo(3);
        assertThat(p.get("resumeCardId").asString()).isEqualTo(id(cards, 2));
        assertThat(p.get("resumePosition").asInt()).isEqualTo(3);
        assertThat(p.get("finished").asBoolean()).isFalse();

        // A wrong first answer is a miss, but a right answer on a redo counts towards Understood
        String answer = "/v1/reading/" + version + "/checks/" + checkMalaria;
        mvc.perform(json(post(answer), Map.of("option", 0), token))
                .andExpect(jsonPath("$.correct").value(false)).andExpect(jsonPath("$.firstTry").value(true));
        mvc.perform(json(post(answer), Map.of("option", 1), token))
                .andExpect(jsonPath("$.correct").value(true)).andExpect(jsonPath("$.firstTry").value(false));
        mvc.perform(get("/v1/reading/" + version).header("X-Insurer", "demo").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.understood").value(2))
                .andExpect(jsonPath("$.firstAnswers." + checkMalaria).value(true));
        // A wrong answer after a right one takes nothing away
        mvc.perform(json(post(answer), Map.of("option", 0), token)).andExpect(jsonPath("$.correct").value(false));
        mvc.perform(get("/v1/reading/" + version).header("X-Insurer", "demo").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.understood").value(2));
    }

    @Test
    void readingResumesAtTheLastCardAndFinishesAtOneHundredPercent() throws Exception {
        String token = client();
        JsonNode content = content();
        String version = content.get("versionId").asString();
        JsonNode cards = content.get("cards");
        List<String> keyFacts = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            keyFacts.add(id(cards, i));
        }
        mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", keyFacts.subList(0, 5), "lastCardId", id(cards, 4)), token))
                .andExpect(jsonPath("$.resumePosition").value(5));
        // Going back to card 2 makes card 2 the resume point
        mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", List.of(), "lastCardId", id(cards, 1)), token))
                .andExpect(jsonPath("$.resumePosition").value(2))
                .andExpect(jsonPath("$.keyFactsRead").value(5));
        mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", keyFacts, "lastCardId", id(cards, 7)), token))
                .andExpect(jsonPath("$.readPercent").value(100))
                .andExpect(jsonPath("$.finished").value(true))
                .andExpect(jsonPath("$.resumePosition").value(8));

        JsonNode list = read(mvc.perform(get("/v1/reading?versionIds=" + version).header("X-Insurer", "demo")
                .header("Authorization", "Bearer " + token)));
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).get("readPercent").asInt()).isEqualTo(100);
    }

    @Test
    void savesAndAnswersArrivingTogetherAllSucceed() throws Exception {
        JsonNode content = content();
        String version = content.get("versionId").asString();
        JsonNode cards = content.get("cards");
        String checkId = cards.get(1).get("check").get("id").asString();
        List<String> viewed = List.of(id(cards, 0), id(cards, 1), id(cards, 2));
        // A few readers, because one pair of requests can miss each other by chance
        for (int round = 0; round < 5; round++) {
            String token = client();
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                calls.add(() -> mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", viewed), token))
                        .andReturn().getResponse().getStatus());
                calls.add(() -> mvc.perform(json(post("/v1/reading/" + version + "/checks/" + checkId), Map.of("option", 0), token))
                        .andReturn().getResponse().getStatus());
            }
            try (var pool = Executors.newFixedThreadPool(calls.size())) {
                for (var result : pool.invokeAll(calls)) {
                    assertThat(result.get()).isEqualTo(200);
                }
            }
        }
    }

    @Test
    void savingProgressNeedsAnAccountAndCardsOfThatVersion() throws Exception {
        JsonNode content = content();
        String version = content.get("versionId").asString();
        mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", List.of())))
                .andExpect(status().isUnauthorized());
        String token = client();
        mvc.perform(json(put("/v1/reading/" + version), Map.of("viewed", List.of(UUID.randomUUID().toString())), token))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("unknown_card"));
        mvc.perform(json(put("/v1/reading/" + UUID.randomUUID()), Map.of("viewed", List.of()), token))
                .andExpect(status().isNotFound());
    }

    @Test
    @Transactional
    void aClientMidReadKeepsTheirVersionAfterAnUpdate() throws Exception {
        // Read through JDBC: this test's transaction must not hold the version in JPA's cache
        String v1 = jdbc.queryForObject("select id::text from content_versions where product_id = ? and language = 'en' "
                + "and status = 'published'", String.class, productId);
        UUID editor = jdbc.queryForObject("select id from staff_users where email = 'content.editor@demo.ugainsurance.test'", UUID.class);
        UUID approver = jdbc.queryForObject("select id from staff_users where email = 'compliance.officer@demo.ugainsurance.test'", UUID.class);
        int next = jdbc.queryForObject("select max(version_no) + 1 from content_versions where product_id = ? and language = 'en'",
                Integer.class, productId);
        jdbc.update("update content_versions set status = 'retired', retired_at = now() where id = ?::uuid", v1);
        UUID v2 = jdbc.queryForObject("insert into content_versions (insurer_id, product_id, language, version_no, title, status, "
                + "created_by, submitted_by, approved_by, approved_at, published_at) values (?, ?, 'en', ?, 'Personal Accident Cover', "
                + "'published', ?, ?, ?, now(), now()) returning id", UUID.class, insurer, productId, next, editor, editor, approver);

        mvc.perform(get("/v1/products/" + productId + "/content").header("X-Insurer", "demo"))
                .andExpect(jsonPath("$.versionId").value(v2.toString()));
        mvc.perform(get("/v1/versions/" + v1).header("X-Insurer", "demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("retired"))
                .andExpect(jsonPath("$.currentVersionId").value(v2.toString()))
                .andExpect(jsonPath("$.cards.length()").value(9));
    }

    // ---- anonymous reading analytics ----

    @Test
    void timePerCardIsKeptAgainstARandomIdNotTheAccount() throws Exception {
        JsonNode cards = content().get("cards");
        JsonNode accepted = read(mvc.perform(json(post("/v1/reading/events"), Map.of("deviceId", deviceId, "events", List.of(
                Map.of("cardId", id(cards, 0), "seconds", 14),
                Map.of("cardId", id(cards, 1), "seconds", 99999, "checkCorrect", true),
                Map.of("cardId", UUID.randomUUID().toString(), "seconds", 3)))))
                .andExpect(status().isAccepted()));
        assertThat(accepted.get("accepted").asInt()).isEqualTo(2);   // the unknown card is dropped
        Integer longest = jdbc.queryForObject("select max(seconds) from card_view_events where device_random_id = ?",
                Integer.class, deviceId);
        assertThat(longest).isEqualTo(ReadingAnalytics.MAX_SECONDS);

        mvc.perform(json(post("/v1/reading/events"), Map.of("deviceId", "+256772000111", "events", List.of())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_device_id"));
    }

    @Test
    void aClientWhoTurnedAnalyticsOffSendsNothing() throws Exception {
        String token = client();   // no analytics consent recorded: off by default (FR-A-04)
        JsonNode cards = content().get("cards");
        mvc.perform(json(post("/v1/reading/events"),
                        Map.of("deviceId", deviceId, "events", List.of(Map.of("cardId", id(cards, 0), "seconds", 5))), token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.accepted").value(0));
    }

    @Test
    void eventsOlderThanTwelveMonthsAreDeleted() {
        UUID card = jdbc.queryForObject("select id from cards limit 1", UUID.class);
        jdbc.update("insert into card_view_events (insurer_id, device_random_id, card_id, seconds, viewed_at) "
                + "values (?, ?, ?, 5, now() - interval '13 months'), (?, ?, ?, 5, now() - interval '11 months')",
                insurer, deviceId, card, insurer, deviceId, card);
        analytics.deleteExpired();
        Integer left = jdbc.queryForObject("select count(*) from card_view_events where device_random_id = ?", Integer.class, deviceId);
        assertThat(left).isEqualTo(1);
    }

    // ---- helpers ----

    private String client() {
        String phone = "+2567" + (10_000_000 + ThreadLocalRandom.current().nextInt(89_999_999));
        UUID id = jdbc.queryForObject("insert into clients (insurer_id, phone) values (?, ?) returning id", UUID.class, insurer, phone);
        clients.add(id);
        return tokens.accessToken(id, insurer, "learn-test-device");
    }

    private JsonNode content() throws Exception {
        return read(mvc.perform(get("/v1/products/" + productId + "/content").header("X-Insurer", "demo")).andExpect(status().isOk()));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Object body) {
        return req.header("X-Insurer", "demo").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Object body, String token) {
        return json(req, body).header("Authorization", "Bearer " + token);
    }

    private JsonNode read(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String id(JsonNode cards, int index) {
        return cards.get(index).get("id").asString();
    }

    private static JsonNode find(JsonNode list, String code) {
        for (JsonNode p : list) {
            if (code.equals(p.get("code").asString())) {
                return p;
            }
        }
        throw new AssertionError("No product " + code);
    }
}
