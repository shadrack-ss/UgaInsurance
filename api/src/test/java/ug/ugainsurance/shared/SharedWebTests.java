package ug.ugainsurance.shared;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The error format (SDD 3.4.3), the X-Insurer header and the Idempotency-Key filter, through
 * real HTTP requests to a test-only controller. Uses the local database and the seeded "demo" insurer.
 */
@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@Import(SharedWebTests.TestSetup.class)
class SharedWebTests {

    static final UUID CLIENT_ID = UUID.randomUUID();
    static final AtomicInteger created = new AtomicInteger();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper json;

    @BeforeEach
    void reset() {
        created.set(0);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from idempotency_keys where owner_id = ?", CLIENT_ID);
    }

    // ---- error format ----

    @Test
    void apiExceptionUsesTheSharedShape() throws Exception {
        mvc.perform(post("/v1/test/fail"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("policy_inactive"))
                .andExpect(jsonPath("$.message").value("This policy is not active on the incident date"))
                .andExpect(jsonPath("$.field").value("incidentAt"));
    }

    @Test
    void validationErrorsNameTheField() throws Exception {
        mvc.perform(post("/v1/test/things").contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.field").value("name"));
    }

    @Test
    void unknownPathsGetACode() throws Exception {
        mvc.perform(post("/v1/test/no-such-thing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    // ---- insurer ----

    @Test
    void unknownInsurerIsRefused() throws Exception {
        mvc.perform(post("/v1/test/things").header("X-Insurer", "nobody")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("unknown_insurer"));
    }

    @Test
    void defaultInsurerIsUsedWithoutTheHeader() throws Exception {
        mvc.perform(post("/v1/test/things").contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"x\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.insurerId").isNotEmpty());
    }

    @Test
    void aSwitchedOffModuleIsRefused() throws Exception {
        jdbc.update("insert into insurers (code, name, enabled_modules) values ('no-claims', 'No Claims Ltd', "
                + "'{\"learn\": true, \"apply\": true, \"claim\": false}') on conflict (code) do nothing");
        try {
            mvc.perform(post("/v1/claims/probe").header("X-Insurer", "no-claims"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("module_disabled"));
            mvc.perform(post("/v1/claims/probe").header("X-Insurer", "demo"))
                    .andExpect(status().isOk());
        } finally {
            jdbc.update("delete from insurers where code = 'no-claims'");
        }
    }

    // ---- idempotency ----

    @Test
    void aRetryReturnsTheFirstResponseAndCreatesNothingNew() throws Exception {
        String body = "{\"name\": \"claim\"}";
        String first = mvc.perform(post("/v1/test/things").header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/v1/test/things").header("Idempotency-Key", "k-1")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(result -> assertThat(json.readTree(result.getResponse().getContentAsString()))
                        .isEqualTo(json.readTree(first))); // same values; jsonb does not keep key order

        assertThat(created.get()).isEqualTo(1);
    }

    @Test
    void theSameKeyWithADifferentBodyIsRefused() throws Exception {
        mvc.perform(post("/v1/test/things").header("Idempotency-Key", "k-2")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"a\"}"));
        mvc.perform(post("/v1/test/things").header("Idempotency-Key", "k-2")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"b\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("idempotency_key_reused"));
        assertThat(created.get()).isEqualTo(1);
    }

    @Test
    void aServerErrorFreesTheKeyForARetry() throws Exception {
        mvc.perform(post("/v1/test/boom").header("Idempotency-Key", "k-3"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("internal_error"));
        Integer rows = jdbc.queryForObject(
                "select count(*) from idempotency_keys where owner_id = ? and key = 'k-3'", Integer.class, CLIENT_ID);
        assertThat(rows).isZero();
    }

    @Test
    void theRecordAndItsKeyCommitTogether() throws Exception {
        jdbc.execute("create table if not exists test_idem_things (id uuid primary key, name text)");
        try {
            mvc.perform(post("/v1/test/write-then-fail").header("Idempotency-Key", "k-4")).andExpect(status().isInternalServerError());
            mvc.perform(post("/v1/test/write-then-refuse").header("Idempotency-Key", "k-5")).andExpect(status().isUnprocessableContent());
            mvc.perform(post("/v1/test/write").header("Idempotency-Key", "k-6")).andExpect(status().isCreated());
            mvc.perform(post("/v1/test/write").header("Idempotency-Key", "k-6"))
                    .andExpect(status().isCreated()).andExpect(header().string("Idempotency-Replayed", "true"));

            // A server error keeps neither the record nor the key; a refusal keeps only its answer
            assertThat(jdbc.queryForObject("select count(*) from test_idem_things", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from idempotency_keys where owner_id = ? and key = 'k-4'",
                    Integer.class, CLIENT_ID)).isZero();
            assertThat(jdbc.queryForObject("select response_status from idempotency_keys where owner_id = ? and key = 'k-5'",
                    Integer.class, CLIENT_ID)).isEqualTo(422);
            mvc.perform(post("/v1/test/write-then-refuse").header("Idempotency-Key", "k-5"))
                    .andExpect(status().isUnprocessableContent()).andExpect(header().string("Idempotency-Replayed", "true"));
        } finally {
            jdbc.execute("drop table test_idem_things");
        }
    }

    // ---- test-only wiring ----

    record ThingRequest(@NotBlank String name) {
    }

    @RestController
    static class TestController {

        @PostMapping("/v1/test/things")
        org.springframework.http.ResponseEntity<Map<String, Object>> create(@Valid @RequestBody ThingRequest request) {
            created.incrementAndGet();
            return org.springframework.http.ResponseEntity.status(201).body(Map.of(
                    "id", UUID.randomUUID().toString(),
                    "name", request.name(),
                    "insurerId", InsurerContext.require().toString()));
        }

        @PostMapping("/v1/test/fail")
        void fail() {
            throw ApiException.unprocessable("policy_inactive", "This policy is not active on the incident date", "incidentAt");
        }

        @org.springframework.beans.factory.annotation.Autowired
        JdbcTemplate jdbc;

        @PostMapping("/v1/test/write")
        org.springframework.http.ResponseEntity<Map<String, Object>> write() {
            UUID id = UUID.randomUUID();
            jdbc.update("insert into test_idem_things (id, name) values (?, 'kept')", id);
            return org.springframework.http.ResponseEntity.status(201).body(Map.of("id", id.toString()));
        }

        @PostMapping("/v1/test/write-then-fail")
        void writeThenFail() {
            jdbc.update("insert into test_idem_things (id, name) values (?, 'lost')", UUID.randomUUID());
            throw new IllegalStateException("crashed after writing");
        }

        @PostMapping("/v1/test/write-then-refuse")
        void writeThenRefuse() {
            jdbc.update("insert into test_idem_things (id, name) values (?, 'refused')", UUID.randomUUID());
            throw ApiException.unprocessable("refused", "Not allowed", null);
        }

        @PostMapping("/v1/claims/probe")
        void claimsProbe() {
        }

        @PostMapping("/v1/test/boom")
        void boom() {
            throw new IllegalStateException("database exploded");
        }
    }

    @TestConfiguration
    static class TestSetup {

        @Bean
        TestController testController() {
            return new TestController();
        }

        /** Every request in these tests is signed in as a client of the demo insurer. */
        @Bean
        org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer signedInClient(ClientTokens tokens, JdbcTemplate jdbc) {
            return builder -> {
                UUID demo = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
                builder.defaultRequest(post("/").header("Authorization", "Bearer " + tokens.accessToken(CLIENT_ID, demo, "test-device")));
            };
        }
    }
}
