package ug.ugainsurance.claims;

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
 * Claims (UC-04, UC-07; FR-C-01 to FR-C-07, FR-C-10, FR-C-11, FR-C-14, FR-S-18) through real HTTP
 * requests on the dev seed. A Funeral Cover policy is bought and paid with the mock mobile money
 * provider, then claimed on. Uses the local database.
 */
@AutoConfigureMockMvc
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class ClaimsTests {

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
    ClaimFollowUp followUp;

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
    void theGuideCountsTheDeadlineFromTheDayItHappened() throws Exception {
        String client = client();
        String policy = activePolicy(client);
        String ten = java.time.LocalDate.now().minusDays(10).toString();
        call(get("/v1/policies/" + policy + "/claim-guide?incidentDate=" + ten), null, client)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noticeDays").value(90))
                .andExpect(jsonPath("$.daysLeft").value(80))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.types[0].code").value("death_of_insured"))
                .andExpect(jsonPath("$.types[0].checklist[0].required").value(true));
        String old = java.time.LocalDate.now().minusDays(100).toString();
        call(get("/v1/policies/" + policy + "/claim-guide?incidentDate=" + old), null, client)
                .andExpect(jsonPath("$.late").value(true)).andExpect(jsonPath("$.daysLeft").value(-10));
        String soon = java.time.LocalDate.now().minusDays(88).toString();
        call(get("/v1/policies/" + policy + "/claim-guide?incidentDate=" + soon), null, client)
                .andExpect(jsonPath("$.deadlineSoon").value(true));
    }

    @Test
    void aPolicyStillAwaitingPaymentCannotBeClaimedOn() throws Exception {
        String client = client();
        String policy = signedPolicy(client);
        call(get("/v1/policies/" + policy + "/claim-guide"), null, client)
                .andExpect(jsonPath("$.canClaim").value(false));
        call(post("/v1/claims"), report(policy, "draft-await-0001", 3), client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("policy_not_in_force"));
    }

    @Test
    void aReportedClaimIsAssessedApprovedAboveTheLimitByAManagerAndPaid() throws Exception {
        String client = client();
        String policy = activePolicy(client);
        JsonNode claim = read(call(post("/v1/claims"), report(policy, "draft-happy-0001", 3), client)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("reported"))
                .andExpect(jsonPath("$.stage").value("Reported"))
                .andExpect(jsonPath("$.late").value(false))
                .andExpect(jsonPath("$.beneficiaries.length()").value(2)));
        String id = claim.get("id").asString();
        assertThat(claim.get("claimNo").asString()).matches("CLM-\\d{4}-\\d+");
        // The same draft ID sent again returns the same claim
        call(post("/v1/claims"), report(policy, "draft-happy-0001", 3), client)
                .andExpect(jsonPath("$.id").value(id));
        assertThat(jdbc.queryForObject("select count(*) from claims where client_id = ?", Integer.class, clients.get(0))).isEqualTo(1);

        // The checklist: a death certificate is needed; adding it ticks the line
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.checklist[0].provided").value(false));
        upload(client, id, "death", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.checklist[0].provided").value(true))
                .andExpect(jsonPath("$.documents[0].kind").value("death_certificate"));

        // Staff: the queue, then take it
        mvc.perform(get("/v1/staff/claims?view=new").header("X-Insurer", "demo").with(as(signIn, StaffAuth.CLAIMS_OFFICER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='" + id + "')]").exists());
        staff(post("/v1/staff/claims/" + id + "/approve"), Map.of("lossUgx", 1_000_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("not_assigned"));
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("under_assessment")).andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.beneficiaryContacts.length()").value(2));
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("already_assigned"));
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.stage").value("Being assessed"));

        // An adjuster's findings are recorded by the officer
        staff(post("/v1/staff/claims/" + id + "/findings"), Map.of("partyType", "investigator", "partyName", "Kato & Partners",
                "reportDate", java.time.LocalDate.now().toString(), "recommendation", "The documents are genuine; pay in full."),
                StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk()).andExpect(jsonPath("$.findings[0].partyName").value("Kato & Partners"));

        // 2,500,000 is above the officer's 2,000,000 limit: it waits for a claims manager
        staff(post("/v1/staff/claims/" + id + "/approve"), Map.of("lossUgx", 2_500_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("under_assessment"))
                .andExpect(jsonPath("$.pendingPayout.payoutUgx").value(2_500_000));
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.decision").doesNotExist());
        staff(post("/v1/staff/claims/" + id + "/approve"), Map.of("lossUgx", 2_500_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("approval_pending"));
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'claims' and entity_id = ?::uuid and status = 'pending'",
                String.class, id);
        // Not the officer's own request, and not another officer: only a claims manager
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "ok"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isForbidden());
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "ok"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("not_your_approval"));
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Documents checked"), StaffAuth.CLAIMS_MANAGER)
                .andExpect(status().isOk());
        call(get("/v1/claims/" + id), null, client)
                .andExpect(jsonPath("$.status").value("approved"))
                .andExpect(jsonPath("$.decision.outcome").value("approved"))
                .andExpect(jsonPath("$.decision.amountApprovedUgx").value(2_500_000));
        staff(post("/v1/staff/claims/" + id + "/mark-paid"), Map.of("reference", "MP2610001"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isForbidden());
        staff(post("/v1/staff/claims/" + id + "/mark-paid"), Map.of("reference", "MP2610001"), StaffAuth.CLAIMS_MANAGER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("paid"));
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.stage").value("Paid"));

        // Every move wrote an event; no SMS carries an amount
        assertThat(jdbc.queryForList("select to_status from claim_events where claim_id = ?::uuid order by at", String.class, id))
                .containsExactly("reported", "under_assessment", "approved", "paid");
        assertThat(jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms'", String.class, clients.get(0)))
                .noneMatch(b -> b.contains("2,500,000") || b.contains("2500000"));
    }

    @Test
    void anApprovalWithinTheLimitTakesTheExcessOffAndNeedsNoSecondPerson() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-small-0001", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/approve"), Map.of("lossUgx", 900_000, "excessUgx", 100_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("approved"))
                .andExpect(jsonPath("$.decision.amountApprovedUgx").value(800_000))
                .andExpect(jsonPath("$.decision.excessUgx").value(100_000));
        // More than the sum insured is refused
        String second = reportedClaim(client, activePolicy(client), "draft-small-0002", 3);
        staff(post("/v1/staff/claims/" + second + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + second + "/approve"), Map.of("lossUgx", 9_000_000), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("above_sum_insured"));
    }

    @Test
    void aDeclineCitesAClauseAndTheClientHearsOnlyAfterASecondOfficerAgrees() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-decline-01", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/decline"), Map.of("clause", "", "reason", "Death within the first six months."),
                StaffAuth.CLAIMS_OFFICER).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("clause_required"));
        staff(post("/v1/staff/claims/" + id + "/decline"),
                Map.of("clause", "Clause 5.2 - Waiting period", "reason", "The insured person died within the six-month waiting period."),
                StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("decline_awaiting_approval"))
                .andExpect(jsonPath("$.pendingDecline.clause").value("Clause 5.2 - Waiting period"));
        // The client is not told yet
        call(get("/v1/claims/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("Being assessed")).andExpect(jsonPath("$.decision").doesNotExist());
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'claims' and entity_id = ?::uuid and status = 'pending'",
                String.class, id);
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "ok"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own_request"));
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Clause applies"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isOk());
        call(get("/v1/claims/" + id), null, client)
                .andExpect(jsonPath("$.status").value("declined"))
                .andExpect(jsonPath("$.decision.outcome").value("declined"))
                .andExpect(jsonPath("$.decision.clause").value("Clause 5.2 - Waiting period"))
                .andExpect(jsonPath("$.decision.howToComplain").isNotEmpty());
        assertThat(jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms'", String.class, clients.get(0)))
                .noneMatch(b -> b.contains("waiting period"));
    }

    @Test
    void aSecondOfficerWhoDoesNotAgreeSendsTheClaimBackToAssessment() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-notagree-1", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/decline"),
                Map.of("clause", "Clause 7", "reason", "The documents do not match the policy holder."), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk());
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'claims' and entity_id = ?::uuid and status = 'pending'",
                String.class, id);
        staff(post("/v1/staff/approvals/" + approval + "/reject"), Map.of("reason", "The names do match; please check again"),
                StaffAuth.CLAIMS_OFFICER2).andExpect(status().isOk());
        staff(get("/v1/staff/claims/" + id), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(jsonPath("$.status").value("under_assessment")).andExpect(jsonPath("$.canDecide").value(true));
        assertThat(jdbc.queryForObject("select decision_clause from claims where id = ?::uuid", String.class, id)).isNull();
    }

    @Test
    void askingForDocumentsStopsTheClockUntilTheClientReplies() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-docs-00001", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/request-documents"), Map.of("note", "short"), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isBadRequest());
        staff(post("/v1/staff/claims/" + id + "/request-documents"),
                Map.of("note", "Please add the burial permit from the district office.", "dueDays", 5), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("documents_requested"));
        call(get("/v1/claims/" + id), null, client)
                .andExpect(jsonPath("$.stage").value("More documents needed"))
                .andExpect(jsonPath("$.docsRequest.note").value("Please add the burial permit from the district office."));
        // Nothing added yet: the reply is refused
        call(post("/v1/claims/" + id + "/documents-sent"), Map.of(), client)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("nothing_added"));
        jdbc.update("update claims set docs_requested_at = now() - interval '3 hours' where id = ?::uuid", id);
        long due = jdbc.queryForObject("select extract(epoch from target_due_at) from claims where id = ?::uuid", Double.class, id).longValue();
        upload(client, id, null, "burial_permit").andExpect(status().isCreated());
        call(post("/v1/claims/" + id + "/documents-sent"), Map.of("note", "Added the permit"), client)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("under_assessment"));
        Map<String, Object> row = jdbc.queryForMap("select clock_paused_seconds, extract(epoch from target_due_at) as due from claims where id = ?::uuid", id);
        assertThat(((Number) row.get("clock_paused_seconds")).longValue()).isBetween(10_700L, 10_900L);
        assertThat(((Number) row.get("due")).longValue()).isGreaterThan(due + 10_000);
    }

    @Test
    void aLateClaimIsAcceptedAndMarkedLateNeverDeclined() throws Exception {
        String client = client();
        String policy = activePolicy(client);
        call(post("/v1/claims"), report(policy, "draft-late-000001", 100), client)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("reported")).andExpect(jsonPath("$.late").value(true));
        call(post("/v1/claims"), report(policy, "draft-future-0001", -2), client)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("invalid_incident_time"));
    }

    @Test
    void healthClaimsAreHiddenFromOfficersWithoutThePermissionAndTheyCannotWorkOnThem() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-health-001", 3);
        jdbc.update("update claims set has_health = true where id = ?::uuid", id);
        // Esther has no health-data permission
        staff(get("/v1/staff/claims?view=open"), null, StaffAuth.CLAIMS_OFFICER2)
                .andExpect(jsonPath("$[?(@.id=='" + id + "')].healthHidden").value(true));
        staff(get("/v1/staff/claims/" + id), null, StaffAuth.CLAIMS_OFFICER2)
                .andExpect(jsonPath("$.healthHidden").value(true)).andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.documents.length()").value(0)).andExpect(jsonPath("$.canTake").value(false));
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("health_permission_required"));
        staff(post("/v1/staff/claims/" + id + "/messages"), Map.of("body", "Hello"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isForbidden());
        // Peter has it
        staff(get("/v1/staff/claims/" + id), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(jsonPath("$.healthHidden").value(false)).andExpect(jsonPath("$.description").isNotEmpty());
        assertThat(jdbc.queryForObject("select count(*) from audit_events where action = 'claim_health_viewed' and entity_id = ?::uuid",
                Integer.class, id)).isEqualTo(1);
        // A decline of a health claim cannot be agreed by an officer without the permission
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/decline"),
                Map.of("clause", "Clause 3", "reason", "The treatment was not caused by an accident."), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk());
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'claims' and entity_id = ?::uuid and status = 'pending'",
                String.class, id);
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "ok"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("health_permission_required"));
    }

    @Test
    void theClientAndTheOfficerCanWriteToEachOther() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-msg-000001", 3);
        staff(post("/v1/staff/claims/" + id + "/messages"), Map.of("body", "Please confirm the date of the funeral."), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].senderType").value("staff"));
        call(get("/v1/claims"), null, client).andExpect(jsonPath("$[0].unreadMessages").value(1));
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.messages[0].body").value("Please confirm the date of the funeral."))
                .andExpect(jsonPath("$.messages[0].senderName").value("Peter Okello"));
        call(get("/v1/claims"), null, client).andExpect(jsonPath("$[0].unreadMessages").value(0));
        call(post("/v1/claims/" + id + "/messages"), Map.of("body", "It is on Saturday."), client)
                .andExpect(status().isOk()).andExpect(jsonPath("$.messages[1].mine").value(true));
        staff(get("/v1/staff/claims/" + id), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(jsonPath("$.messages[1].senderType").value("client"));
        call(post("/v1/claims/" + id + "/messages"), Map.of("body", " "), client).andExpect(status().isBadRequest());
        // The SMS only says there is a message
        assertThat(jdbc.queryForList("select body from notifications where client_id = ? and channel = 'sms' and template = 'claim_message'",
                String.class, clients.get(0))).allMatch(b -> !b.contains("funeral"));
    }

    @Test
    void clientsCannotSeeOrChangeOtherClientsClaims() throws Exception {
        String owner = client();
        String id = reportedClaim(owner, activePolicy(owner), "draft-owner-0001", 3);
        String other = client();
        call(get("/v1/claims/" + id), null, other).andExpect(status().isNotFound());
        call(post("/v1/claims/" + id + "/messages"), Map.of("body", "hello there"), other).andExpect(status().isNotFound());
        call(get("/v1/claims"), null, other).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/v1/staff/claims").header("X-Insurer", "demo").header("Authorization", "Bearer " + owner))
                .andExpect(status().isForbidden());
        staff(get("/v1/staff/claims"), null, StaffAuth.UNDERWRITER).andExpect(status().isForbidden());
    }

    // ---- claim helpers ----

    @Test
    void aClaimPastItsTargetIsFlaggedOnceAndShownAsOverdue() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-overdue-01", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        followUp.flagOverdue();
        assertThat(jdbc.queryForObject("select overdue_flagged_at from claims where id = ?::uuid", Object.class, id)).isNull();
        jdbc.update("update claims set target_due_at = now() - interval '1 day' where id = ?::uuid", id);
        followUp.flagOverdue();
        assertThat(jdbc.queryForObject("select overdue_flagged_at from claims where id = ?::uuid", Object.class, id)).isNotNull();
        staff(get("/v1/staff/claims/" + id), null, StaffAuth.CLAIMS_OFFICER).andExpect(jsonPath("$.overdue").value(true));
        // Flagged once: the time does not move on the next run
        Object first = jdbc.queryForObject("select overdue_flagged_at from claims where id = ?::uuid", Object.class, id);
        followUp.flagOverdue();
        assertThat(jdbc.queryForObject("select overdue_flagged_at from claims where id = ?::uuid", Object.class, id)).isEqualTo(first);
    }

    @Test
    void whileDocumentsAreAskedForTheClaimIsNeverOverdue() throws Exception {
        String client = client();
        String id = reportedClaim(client, activePolicy(client), "draft-overdue-02", 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/request-documents"),
                Map.of("note", "Please send the burial permit", "dueDays", 7), StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isOk());
        jdbc.update("update claims set target_due_at = now() - interval '1 day' where id = ?::uuid", id);
        followUp.flagOverdue();
        assertThat(jdbc.queryForObject("select overdue_flagged_at from claims where id = ?::uuid", Object.class, id)).isNull();
    }

    @Test
    void aDeclinedClaimCanBeReviewedOnceByADifferentOfficer() throws Exception {
        String client = client();
        String id = declinedClaim(client, "draft-review-001");
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.reviewUntil").isNotEmpty())
                .andExpect(jsonPath("$.reviewRequested").value(false));
        call(post("/v1/claims/" + id + "/review"), Map.of("why", "short"), client)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid_reason"));
        call(post("/v1/claims/" + id + "/review"), Map.of("why", "The policy was bought months before my father died."), client)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("under_assessment"))
                .andExpect(jsonPath("$.reviewRequested").value(true)).andExpect(jsonPath("$.reviewUntil").doesNotExist());
        // The officer who proposed the decline cannot take the review; another can
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("different_officer_required"));
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER2).andExpect(status().isOk());
        // One review per decision
        call(post("/v1/claims/" + id + "/review"), Map.of("why", "Please look at it again, I have more proof."), client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("review_not_possible"));
        // A claim being reviewed is not auto-closed
        jdbc.update("update claims set decided_at = now() - interval '40 days' where id = ?::uuid", id);
        followUp.closeOld();
        assertThat(jdbc.queryForObject("select status from claims where id = ?::uuid", String.class, id)).isEqualTo("under_assessment");
    }

    @Test
    void aDeclinedClaimNobodyDisputedClosesAfterThirtyDaysAndTheReviewWindowEndsWithIt() throws Exception {
        String client = client();
        String id = declinedClaim(client, "draft-autoclose1");
        jdbc.update("update claims set decided_at = now() - interval '29 days' where id = ?::uuid", id);
        followUp.closeOld();
        assertThat(jdbc.queryForObject("select status from claims where id = ?::uuid", String.class, id)).isEqualTo("declined");
        jdbc.update("update claims set decided_at = now() - interval '31 days' where id = ?::uuid", id);
        call(post("/v1/claims/" + id + "/review"), Map.of("why", "I would like this looked at again, please."), client)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("review_not_possible"));
        followUp.closeOld();
        call(get("/v1/claims/" + id), null, client).andExpect(jsonPath("$.status").value("closed"));
        assertThat(jdbc.queryForObject("select closed_at from claims where id = ?::uuid", Object.class, id)).isNotNull();
        assertThat(jdbc.queryForList("select body from notifications where client_id = ? and template = 'claim_closed'", String.class,
                clients.get(0))).isNotEmpty();
    }

    /** A claim declined by the first officer and agreed by the second, as the client sees it. */
    private String declinedClaim(String client, String draft) throws Exception {
        String id = reportedClaim(client, activePolicy(client), draft, 3);
        staff(post("/v1/staff/claims/" + id + "/take"), null, StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        staff(post("/v1/staff/claims/" + id + "/decline"),
                Map.of("clause", "Clause 5.2 - Waiting period", "reason", "The insured person died within the six-month waiting period."),
                StaffAuth.CLAIMS_OFFICER).andExpect(status().isOk());
        String approval = jdbc.queryForObject("select id::text from approval where entity = 'claims' and entity_id = ?::uuid and status = 'pending'",
                String.class, id);
        staff(post("/v1/staff/approvals/" + approval + "/approve"), Map.of("reason", "Clause applies"), StaffAuth.CLAIMS_OFFICER2)
                .andExpect(status().isOk());
        return id;
    }

    private Map<String, Object> report(String policy, String draftId, int daysAgo) {
        return Map.of("clientDraftId", draftId, "policyId", policy, "type", "death_of_insured",
                "incidentAt", OffsetDateTime.now().minusDays(daysAgo).toString(),
                "description", "My father passed away at home and the funeral was held in Wakiso.", "amountClaimedUgx", 3_000_000);
    }

    private String reportedClaim(String client, String policy, String draftId, int daysAgo) throws Exception {
        return read(call(post("/v1/claims"), report(policy, draftId, daysAgo), client).andExpect(status().isCreated())).get("id").asString();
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

    /** A signed and paid Funeral Cover policy: cover is active, so a claim can be reported. */
    private String activePolicy(String client) throws Exception {
        String policy = signedPolicy(client);
        JsonNode pay = read(call(post("/v1/policies/" + policy + "/payments"), Map.of("provider", "mtn"), client).andExpect(status().isCreated()));
        mvc.perform(post("/dev/mobile-money/" + pay.get("reference").asString()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("answer", "approve")))).andExpect(status().isOk());
        call(get("/v1/policies/" + policy), null, client).andExpect(jsonPath("$.status").value("active"));
        return policy;
    }

    // ---- helpers ----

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
