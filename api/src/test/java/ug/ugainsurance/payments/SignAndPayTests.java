package ug.ugainsurance.payments;

import ug.ugainsurance.StaffAuth;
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
import java.time.Instant;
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
import ug.ugainsurance.notifications.sms.MockSmsGateway;
import ug.ugainsurance.shared.security.ClientTokens;
import ug.ugainsurance.staff.StaffSignInService;

/**
 * Signing and paying (UC-03; FR-P-05 to FR-P-07, FR-M-01 to FR-M-04) through real HTTP
 * requests on the dev seed: a Funeral Cover application is quoted, then confirmed, signed with
 * the SMS code and paid with the mock mobile money provider. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class SignAndPayTests {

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

    @Autowired
    MockMobileMoney momo;

    @Autowired
    CallbackSignature signature;

    @Autowired
    Payments payments;

    @Autowired
    Instalments instalments;

    @Autowired
    ug.ugainsurance.applications.RenewalOffers renewals;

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
            List<UUID> apps = jdbc.queryForList("select id from applications where client_id = ?", UUID.class, c);
            List<UUID> policies = jdbc.queryForList("select id from policies where client_id = ?", UUID.class, c);
            jdbc.update("update unmatched_payment set matched_payment_id = null where matched_payment_id in (select id from payments where client_id = ?)", c);
            jdbc.update("delete from payments where client_id = ?", c);
            jdbc.update("update applications set renews_policy_id = null where client_id = ?", c);
            policies.forEach(p -> jdbc.update("delete from approval where entity = 'policies' and entity_id = ?", p));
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
    void aClientConfirmsSignsAndPaysAndCoverStarts() throws Exception {
        String client = client();
        String id = quotedFuneral(client);

        JsonNode summary = read(call(get("/v1/applications/" + id + "/summary"), null, client).andExpect(status().isOk()));
        assertThat(summary.get("quote").get("frequencyOptions").size()).isEqualTo(2);
        assertThat(summary.get("beneficiaries").size()).isEqualTo(2);
        call(post("/v1/applications/" + id + "/signing-code"), null, client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("confirm_first"));
        call(post("/v1/applications/" + id + "/confirm"), Map.of("frequency", "monthly"), client)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("accept_required"));
        call(post("/v1/applications/" + id + "/confirm"), Map.of("frequency", "monthly", "accepted", true), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("confirmed"))
                .andExpect(jsonPath("$.frequency").value("monthly"))
                .andExpect(jsonPath("$.firstPaymentUgx").value(2100));   // 24,000 + 5% = 25,200 a year, 12 x 2,100
        // The confirmation keeps the content version the client read
        assertThat(jdbc.queryForObject("select c.version_id = a.content_version_id from confirmations c "
                + "join quotes q on q.id = c.quote_id join applications a on a.id = q.application_id where a.id = ?::uuid",
                Boolean.class, id)).isTrue();

        String code = sendCode(client, id);
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", wrong(code)), client)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("wrong_code"))
                .andExpect(jsonPath("$.detail").value("That code is not right. 2 tries left."));
        JsonNode signed = read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("signed"))
                .andExpect(jsonPath("$.policy.status").value("awaiting_payment"))
                .andExpect(jsonPath("$.policy.firstPaymentUgx").value(2100)));
        String policy = signed.get("policy").get("id").asString();
        assertThat(signed.get("policy").get("number").asString()).matches("POL-\\d{4}-\\d+");
        // Quote and beneficiaries are frozen once signed
        assertThat(jdbc.queryForObject("select status from quotes where application_id = ?::uuid and status <> 'superseded'",
                String.class, id)).isEqualTo("signed");
        call(put("/v1/applications/" + id + "/beneficiaries"), List.of(person("Grace", "spouse", 100)), client)
                .andExpect(status().isConflict());

        // Pay: the prompt waits on the phone until it is approved
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.amountUgx").value(2100)));
        String payment = pay.get("id").asString();
        call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("payment_in_progress"));
        answer(pay.get("reference").asString(), "approve").andExpect(jsonPath("$.applied").value(true));

        JsonNode paid = read(call(get("/v1/payments/" + payment), null, client).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("successful")));
        assertThat(paid.get("receiptNo").asString()).startsWith("RCT-");
        call(get("/v1/applications/" + id), null, client).andExpect(jsonPath("$.status").value("active"));
        call(get("/v1/policies/" + policy), null, client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("active"))
                .andExpect(jsonPath("$.schedule.length()").value(12))
                .andExpect(jsonPath("$.schedule[0].status").value("paid"))
                .andExpect(jsonPath("$.schedule[1].status").value("due"))
                .andExpect(jsonPath("$.breakdown.yearlyPremiumUgx").value(24000))
                .andExpect(jsonPath("$.breakdown.totalAYearUgx").value(25200))
                .andExpect(jsonPath("$.breakdown.extraForInstalmentsUgx").value(1200))
                .andExpect(jsonPath("$.breakdown.paidUgx").value(2100))
                .andExpect(jsonPath("$.amountDueUgx").value(2100));
        call(get("/v1/payments/" + payment + "/receipt"), null, client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptNo").value(paid.get("receiptNo").asString()))
                .andExpect(jsonPath("$.providerLabel").value("MTN Mobile Money"))
                .andExpect(jsonPath("$.amountUgx").value(2100));
        // The SMS receipt names the receipt number, never the amount (FR-N-04)
        String sms = jdbc.queryForObject("select body from notifications where client_id = ? and channel = 'sms' "
                + "and template = 'payment_received'", String.class, clients.get(0));
        assertThat(sms).contains(paid.get("receiptNo").asString()).doesNotContain("2,100").doesNotContain("2100");
    }

    @Test
    void aCodeWorksOnlyForTheSummaryItWasSentFor() throws Exception {
        String client = client();
        String id = quotedFuneral(client);
        confirm(client, id, "monthly");
        String code = sendCode(client, id);
        // Choosing to pay yearly changes the summary: the code no longer signs it
        confirm(client, id, "yearly");
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("summary_changed"));
        jdbc.update("update signing_record set created_at = now() - interval '2 minutes' where application_id = ?::uuid", id);
        String fresh = sendCode(client, id);
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", fresh), client)
                .andExpect(status().isOk()).andExpect(jsonPath("$.policy.firstPaymentUgx").value(24000));
    }

    @Test
    void threeWrongCodesLockSigningForThirtyMinutes() throws Exception {
        String client = client();
        String id = quotedFuneral(client);
        confirm(client, id, "yearly");
        String code = sendCode(client, id);
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", wrong(code)), client).andExpect(status().isUnprocessableContent());
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", wrong(code)), client)
                .andExpect(jsonPath("$.detail").value("That code is not right. 1 try left."));
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", wrong(code)), client)
                .andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("signing_locked"));
        // Locked: even the right code, or a new code, is refused for 30 minutes
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client).andExpect(status().isLocked());
        jdbc.update("update signing_record set created_at = now() - interval '2 minutes' where application_id = ?::uuid", id);
        call(post("/v1/applications/" + id + "/signing-code"), null, client).andExpect(status().isLocked());
        Long minutes = jdbc.queryForObject("select round(extract(epoch from locked_until - now()) / 60) from signing_record "
                + "where application_id = ?::uuid and locked_until is not null", Long.class, id);
        assertThat(minutes).isBetween(29L, 30L);
    }

    @Test
    void aCodeExpiresAfterFiveMinutes() throws Exception {
        String client = client();
        String id = quotedFuneral(client);
        confirm(client, id, "yearly");
        String code = sendCode(client, id);
        assertThat(jdbc.queryForObject("select round(extract(epoch from expires_at - created_at)) from signing_record "
                + "where application_id = ?::uuid", Long.class, id)).isEqualTo(300L);
        jdbc.update("update signing_record set expires_at = now() - interval '1 second' where application_id = ?::uuid", id);
        call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("code_expired"));
    }

    @Test
    void aDeclinedPaymentFailsWithAReasonAndCanBeRetried() throws Exception {
        String client = client();
        String policy = signedPolicy(client);
        call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "airtel"), client)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("wrong_network"));
        JsonNode first = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client)
                .andExpect(status().isCreated()));
        answer(first.get("reference").asString(), "insufficient_funds");
        call(get("/v1/payments/" + first.get("id").asString()), null, client)
                .andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.failureReason").value("There was not enough money on the mobile money account."))
                .andExpect(jsonPath("$.canRetry").value(true));
        call(get("/v1/payments/" + first.get("id").asString() + "/receipt"), null, client).andExpect(status().isNotFound());
        call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("awaiting_payment"));

        // A retry is a new payment, here from another number on Airtel
        JsonNode retry = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "airtel", "phone", "0751 234 567"), client)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.payerPhone").value("0751 ••• 567")));
        answer(retry.get("reference").asString(), "approve");
        call(get("/v1/policies/" + policy), null, client)
                .andExpect(jsonPath("$.status").value("active"))
                .andExpect(jsonPath("$.payments.length()").value(2));
    }

    @Test
    void anUnansweredPaymentTimesOutAndCanStillSucceedLater() throws Exception {
        String client = client();
        String policy = signedPolicy(client);
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client)
                .andExpect(status().isCreated()));
        String id = pay.get("id").asString();
        jdbc.update("update payments set initiated_at = now() - interval '11 minutes' where id = ?::uuid", id);
        payments.reconcile();
        call(get("/v1/payments/" + id), null, client)
                .andExpect(jsonPath("$.status").value("timed_out")).andExpect(jsonPath("$.canRetry").value(true));
        call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("awaiting_payment"));
        // The payer approves late: the job's status check picks it up and cover starts
        momo.answer(pay.get("reference").asString(), "approve");
        payments.reconcile();
        call(get("/v1/payments/" + id), null, client).andExpect(jsonPath("$.status").value("successful"));
        call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("active"));
    }

    @Test
    void callbacksMustBeSignedAndRecentAndAreAppliedOnce() throws Exception {
        String client = client();
        String policy = signedPolicy(client);
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client)
                .andExpect(status().isCreated()));
        String body = json.writeValueAsString(Map.of("reference", pay.get("reference").asString(), "status", "successful",
                "providerReference", "MPTEST123"));
        long now = Instant.now().getEpochSecond();
        callback("mtn", body, now, "0".repeat(64)).andExpect(status().isUnauthorized());
        callback("mtn", body, now - 600, signature.sign(now - 600, body)).andExpect(status().isUnauthorized());
        callback("mtn", body, now, signature.sign(now, body)).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(true));
        callback("mtn", body, now, signature.sign(now, body)).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(false));
        assertThat(jdbc.queryForObject("select count(*) from payment_schedule where policy_id = ?::uuid and status = 'paid'",
                Integer.class, policy)).isEqualTo(1);
    }

    @Test
    void clientsCannotSeeOrPayOtherClientsPolicies() throws Exception {
        String owner = client();
        String policy = signedPolicy(owner);
        String other = client();
        call(get("/v1/policies/" + policy), null, other).andExpect(status().isNotFound());
        call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), other).andExpect(status().isNotFound());
        call(get("/v1/policies"), null, other).andExpect(jsonPath("$.length()").value(0));
        call(get("/v1/policies"), null, owner).andExpect(jsonPath("$[0].status").value("awaiting_payment"));
    }

    @Test
    void aPolicyNearItsEndGetsARenewalOfferThatIsSignedAndPaidLikeAnyOther() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        // The six months in the first year's exclusion will have been served by the renewal
        String before = jdbc.queryForObject("select waiting_periods::text from products where insurer_id = ? and code = 'funeral'", String.class, insurer);
        jdbc.update("update products set waiting_periods = '[{\"months\": 6, \"terms\": [\"Death from illness in the first 6 months\"]}]' "
                + "where insurer_id = ? and code = 'funeral'", insurer);
        jdbc.update("update policies set start_date = current_date - 325, end_date = current_date + 40 where id = ?::uuid", policy);
        renewals.run();
        renewals.run();   // the job can run again: one renewal per policy
        List<String> open = jdbc.queryForList("select id::text from applications where renews_policy_id = ?::uuid", String.class, policy);
        assertThat(open).hasSize(1);
        String id = open.get(0);
        assertThat(jdbc.queryForObject("select count(*) from beneficiaries where application_id = ?::uuid", Integer.class, id)).isEqualTo(2);

        staff(post("/v1/staff/applications/" + id + "/take"), null, StaffAuth.UNDERWRITER).andExpect(status().isOk());
        staff(post("/v1/staff/applications/" + id + "/quote"), renewalQuote(30000, null), StaffAuth.UNDERWRITER)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("renewal_note_required"));
        Map<String, Object> again = renewalQuote(30000, "Funeral costs have gone up this year.");
        again.put("exclusions", List.of("Death from illness in the first 6 months"));
        staff(post("/v1/staff/applications/" + id + "/quote"), again, StaffAuth.UNDERWRITER)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("served_waiting_period"));
        staff(post("/v1/staff/applications/" + id + "/quote"), renewalQuote(30000, "Funeral costs have gone up this year."), StaffAuth.UNDERWRITER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewal.lastPremiumUgx").value(24000))
                .andExpect(jsonPath("$.renewal.servedTerms[0]").value("Death from illness in the first 6 months"));
        jdbc.update("update products set waiting_periods = ?::jsonb where insurer_id = ? and code = 'funeral'", before, insurer);

        JsonNode summary = read(call(get("/v1/applications/" + id + "/summary"), null, client).andExpect(status().isOk())
                .andExpect(jsonPath("$.renewal.note").value("Funeral costs have gone up this year."))
                .andExpect(jsonPath("$.renewal.lastPremiumUgx").value(24000))
                .andExpect(jsonPath("$.quote.premiumUgx").value(30000)));
        // The new year starts the day after the old one ends
        assertThat(summary.get("coverStart").asString())
                .isEqualTo(jdbc.queryForObject("select (end_date + 1)::text from policies where id = ?::uuid", String.class, policy));
        String sms = jdbc.queryForObject("select body from notifications where client_id = ? and channel = 'sms' and template = 'renewal_offer'",
                String.class, clients.get(0));
        assertThat(sms).doesNotContain("30,000").doesNotContain("30000");

        confirm(client, id, "yearly");
        String renewed = read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", sendCode(client, id)), client)
                .andExpect(status().isOk())).get("policy").get("id").asString();
        JsonNode pay = read(call(post("/v1/policies/" + renewed + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        answer(pay.get("reference").asString(), "approve");
        // Paid early: the new cover still waits for the old year to finish
        assertThat(jdbc.queryForObject("select n.start_date = o.end_date + 1 and n.status = 'active' from policies n, policies o "
                + "where n.id = ?::uuid and o.id = ?::uuid", Boolean.class, renewed, policy)).isTrue();
        call(get("/v1/policies/" + renewed), null, client).andExpect(jsonPath("$.statusLabel").value("Paid, not started yet"));
        assertThat(jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms' and template = 'payment_received'",
                String.class, clients.get(0))).filteredOn(body -> body.contains("Your cover starts on")).hasSize(1);
    }

    @Test
    void aPolicyNotYetDueGetsNoRenewalAndOneWhoseYearIsOverEnds() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        renewals.run();
        assertThat(jdbc.queryForObject("select count(*) from applications where renews_policy_id = ?::uuid", Integer.class, policy)).isZero();
        jdbc.update("update policies set start_date = current_date - 366, end_date = current_date - 1 where id = ?::uuid", policy);
        renewals.run();
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("expired");
        // Something that happened during the year can still be claimed
        call(get("/v1/policies/" + policy + "/claim-guide"), null, client)
                .andExpect(status().isOk()).andExpect(jsonPath("$.canClaim").value(true));
    }

    // ---- helpers ----

    private static Map<String, Object> renewalQuote(long premium, String note) {
        Map<String, Object> q = new java.util.HashMap<>(Map.of("premiumUgx", premium, "sumInsuredUgx", 5_000_000, "excessUgx", 0,
                "insuredSummary", "Funeral cover for one person", "benefits", List.of("Cash payout"), "exclusions", List.of("Suicide in year one")));
        q.put("renewalNote", note);
        return q;
    }

    @Test
    void anInstalmentIsRemindedOnceAndTheMessageNamesNoAmount() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        jdbc.update("update payment_schedule set due_date = current_date + 2 where id = (select id from payment_schedule where policy_id = ?::uuid and status = 'due' order by due_date limit 1)", policy);
        assertThat(instalments.run().reminded()).isGreaterThanOrEqualTo(1);
        List<String> sms = jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms' and template = 'instalment_due'",
                String.class, clients.get(0));
        assertThat(sms).hasSize(1);
        assertThat(sms.get(0)).doesNotContain("UGX").doesNotContain("2,100").doesNotContain("2100");
        // Not again on the next run
        instalments.run();
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'instalment_due'",
                Integer.class, clients.get(0))).isEqualTo(1);
    }

    @Test
    void aMissedInstalmentStartsGraceAndPayingItRestoresCover() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        jdbc.update("update payment_schedule set due_date = current_date - 1 where id = (select id from payment_schedule where policy_id = ?::uuid and status = 'due' order by due_date limit 1)", policy);
        instalments.run();
        assertThat(jdbc.queryForObject("select status from payment_schedule where policy_id = ?::uuid and due_date = current_date - 1",
                String.class, policy)).isEqualTo("late");
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("grace_period");
        assertThat(jdbc.queryForObject("select grace_until from policies where id = ?::uuid", java.sql.Date.class, policy)).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'instalment_missed'",
                Integer.class, clients.get(0))).isEqualTo(1);
        // Running again changes nothing and tells nobody twice
        instalments.run();
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'instalment_missed'",
                Integer.class, clients.get(0))).isEqualTo(1);
        // Paying what is late brings the policy back to active
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        answer(pay.get("reference").asString(), "approve").andExpect(jsonPath("$.applied").value(true));
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("active");
    }

    @Test
    void aPolicyStillUnpaidWhenGraceEndsIsPausedNotCancelled() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        jdbc.update("update payment_schedule set due_date = current_date - 40, status = 'late' where id = (select id from payment_schedule where policy_id = ?::uuid and status = 'due' order by due_date limit 1)", policy);
        jdbc.update("update policies set status = 'grace_period', grace_until = current_date - 1 where id = ?::uuid", policy);
        instalments.run();
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("paused");
        assertThat(jdbc.queryForObject("select paused_at from policies where id = ?::uuid", Object.class, policy)).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'policy_paused'",
                Integer.class, clients.get(0))).isEqualTo(1);
    }

    @Test
    void cancellingAPolicyBehindOnPaymentNeedsASecondPerson() throws Exception {
        String client = client();
        String policy = monthlyPolicy(client);
        staff(post("/v1/staff/policies/" + policy + "/cancel"), Map.of("reason", "Unpaid for two months"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not_behind"));
        jdbc.update("update policies set status = 'paused', paused_at = now() where id = ?::uuid", policy);
        staff(post("/v1/staff/policies/" + policy + "/cancel"), Map.of("reason", "Unpaid for two months"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().is2xxSuccessful());
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("paused");
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'policies' and entity_id = ?::uuid and status = 'pending'",
                String.class, policy);
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Agreed"), StaffAuth.ADMINISTRATOR)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own_request"));
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Agreed"), StaffAuth.ADMINISTRATOR2)
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select status from policies where id = ?::uuid", String.class, policy)).isEqualTo("cancelled");
        assertThat(jdbc.queryForObject("select count(*) from notifications where client_id = ? and channel = 'sms' and template = 'policy_cancelled'",
                Integer.class, clients.get(0))).isEqualTo(1);
    }

    @Test
    void moneyThatMatchesNoPaymentIsKeptAndAPersonMatchesItToAPolicy() throws Exception {
        String client = client();
        String id = quotedFuneral(client);
        confirm(client, id, "monthly");
        String policy = read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", sendCode(client, id)), client).andExpect(status().isOk()))
                .get("policy").get("id").asString();
        String ref = "STRAY" + ThreadLocalRandom.current().nextInt(100000, 999999);
        String wrongAmount = json.writeValueAsString(Map.of("reference", ref, "status", "successful", "providerReference", "MP-" + ref,
                "amountUgx", 500, "phone", "+256772000111"));
        long now = Instant.now().getEpochSecond();
        callback("mtn", wrongAmount, now, signature.sign(now, wrongAmount)).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(false));
        String rightRef = ref + "B";
        String rightAmount = json.writeValueAsString(Map.of("reference", rightRef, "status", "successful", "providerReference", "MP-" + rightRef,
                "amountUgx", 2100, "phone", "+256772000111"));
        callback("mtn", rightAmount, now, signature.sign(now, rightAmount)).andExpect(status().isOk());
        try {
            staff(get("/v1/staff/finance/unmatched"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isForbidden());
            JsonNode open = read(staff(get("/v1/staff/finance/unmatched"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isOk()));
            String small = null;
            String exact = null;
            for (JsonNode n : open) {
                if (ref.equals(n.get("reference").asString())) small = n.get("id").asString();
                if (rightRef.equals(n.get("reference").asString())) exact = n.get("id").asString();
            }
            assertThat(small).isNotNull();
            assertThat(exact).isNotNull();
            staff(post("/v1/staff/finance/unmatched/" + small + "/match"), Map.of("policyId", policy), StaffAuth.ADMINISTRATOR)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("amount_mismatch"));
            staff(post("/v1/staff/finance/unmatched/" + small + "/refund-due"), Map.of("note", "Pay back to the sender, wrong amount"), StaffAuth.ADMINISTRATOR)
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("refund_due"));
            staff(post("/v1/staff/finance/unmatched/" + exact + "/match"), Map.of("policyId", policy), StaffAuth.ADMINISTRATOR)
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("matched"));
            call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("active"));
            staff(post("/v1/staff/finance/unmatched/" + exact + "/match"), Map.of("policyId", policy), StaffAuth.ADMINISTRATOR)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_state"));
            staff(get("/v1/staff/finance/summary"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isOk());
        } finally {
            jdbc.update("update unmatched_payment set matched_payment_id = null where reference in (?, ?)", ref, rightRef);
            jdbc.update("delete from unmatched_payment where reference in (?, ?)", ref, rightRef);
        }
    }

    @Test
    void failedPaymentsAreListedForFinance() throws Exception {
        String client = client();
        String policy = signedPolicy(client);
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        answer(pay.get("reference").asString(), "decline");
        staff(get("/v1/staff/finance/failed"), null, StaffAuth.ADMINISTRATOR).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.reference=='" + pay.get("reference").asString() + "')].status").value("failed"));
        staff(get("/v1/staff/finance/summary"), null, StaffAuth.ADMINISTRATOR).andExpect(jsonPath("$.failedLast30Days").isNumber());
    }

    private ResultActions staff(MockHttpServletRequestBuilder req, Object body, String subject) throws Exception {
        req.header("X-Insurer", "demo").with(StaffAuth.as(signIn, subject));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(req);
    }

    /** A Funeral Cover policy bought monthly, with the first instalment paid: cover is active, 11 instalments to come. */
    private String monthlyPolicy(String client) throws Exception {
        String id = quotedFuneral(client);
        confirm(client, id, "monthly");
        String code = sendCode(client, id);
        String policy = read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client).andExpect(status().isOk()))
                .get("policy").get("id").asString();
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        answer(pay.get("reference").asString(), "approve").andExpect(jsonPath("$.applied").value(true));
        return policy;
    }

    private String signedPolicy(String client) throws Exception {
        String id = quotedFuneral(client);
        confirm(client, id, "yearly");
        String code = sendCode(client, id);
        return read(call(post("/v1/applications/" + id + "/sign"), Map.of("code", code), client).andExpect(status().isOk()))
                .get("policy").get("id").asString();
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

    private ResultActions callback(String provider, String body, long timestamp, String sig) throws Exception {
        return mvc.perform(post("/v1/hooks/mobile-money/" + provider).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Timestamp", String.valueOf(timestamp)).header("X-Signature", sig));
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
