package ug.ugainsurance.staff;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Second-person approval rules (SDD 3.7.5 ii, v) with a test-only kind of request. */
@SpringBootTest
@Transactional
@Import(ApprovalsTests.Setup.class)
class ApprovalsTests {

    static final List<String> decided = new ArrayList<>();

    @Autowired
    Approvals approvals;

    @Autowired
    JdbcTemplate jdbc;

    Actor underwriter;
    Actor underwriter2;
    Actor administrator;

    @BeforeEach
    void setUp() {
        decided.clear();
        InsurerContext.set(jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class));
        underwriter = actor("underwriter@demo.ugainsurance.test");
        underwriter2 = actor("underwriter2@demo.ugainsurance.test");
        administrator = actor("administrator@demo.ugainsurance.test");
    }

    @Test
    void aSecondUnderwriterAgrees() {
        ApprovalRequest r = approvals.request(underwriter, "application_decline", "applications", UUID.randomUUID(), null, "Risk too high");
        assertThat(approvals.waitingFor(underwriter)).extracting(ApprovalRequest::id).doesNotContain(r.id());
        assertThat(approvals.waitingFor(underwriter2)).extracting(ApprovalRequest::id).contains(r.id());
        ApprovalRequest done = approvals.approve(r.id(), underwriter2, null);
        assertThat(done.status()).isEqualTo("approved");
        assertThat(done.decidedBy()).isEqualTo(underwriter2.id());
        assertThat(decided).containsExactly("approved " + r.entityId());
    }

    @Test
    void nobodyApprovesTheirOwnRequest() {
        ApprovalRequest r = approvals.request(underwriter, "application_decline", "applications", UUID.randomUUID(), null, "Risk too high");
        assertThatThrownBy(() -> approvals.approve(r.id(), underwriter, null))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("own_request");
    }

    @Test
    void theWrongRoleCannotDecide() {
        ApprovalRequest r = approvals.request(underwriter, "application_decline", "applications", UUID.randomUUID(), null, "Risk too high");
        assertThatThrownBy(() -> approvals.approve(r.id(), administrator, null))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("not_your_approval");
    }

    @Test
    void anAmountAboveTheApproversLimitIsRefused() {
        // underwriter2's limit is UGX 5,000,000 in the dev seed
        ApprovalRequest r = approvals.request(underwriter, "application_decline", "applications", UUID.randomUUID(), 9_000_000L, "Big one");
        assertThat(approvals.waitingFor(underwriter2)).extracting(ApprovalRequest::id).doesNotContain(r.id());
        assertThatThrownBy(() -> approvals.approve(r.id(), underwriter2, null))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("above_your_limit");
    }

    @Test
    void aRefusalNeedsAReasonAndIsFinal() {
        ApprovalRequest r = approvals.request(underwriter, "application_decline", "applications", UUID.randomUUID(), null, "Risk too high");
        assertThatThrownBy(() -> approvals.reject(r.id(), underwriter2, " "))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("reason_required");
        approvals.reject(r.id(), underwriter2, "Ask for the medical report first");
        assertThat(decided).containsExactly("rejected " + r.entityId());
        assertThatThrownBy(() -> approvals.approve(r.id(), underwriter2, null))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("already_decided");
    }

    @Test
    void oneOpenRequestPerRecordAndAction() {
        UUID id = UUID.randomUUID();
        approvals.request(underwriter, "application_decline", "applications", id, null, "Risk too high");
        assertThatThrownBy(() -> approvals.request(underwriter2, "application_decline", "applications", id, null, "Again"))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("approval_pending");
    }

    private Actor actor(String email) {
        var row = jdbc.queryForMap("select id, role from staff_users where email = ?", email);
        return Actor.staff((UUID) row.get("id"), (String) row.get("role"));
    }

    @TestConfiguration
    static class Setup {

        /** Stands in for the applications module's decline handler (Day 5). */
        @Bean
        ApprovalHandler testDecline() {
            return new ApprovalHandler() {
                public String action() { return "application_decline"; }
                public Set<String> approverRoles() { return Set.of("underwriter"); }
                public String whyItNeedsASecondPerson() { return "A decline needs a second underwriter"; }
                public void approved(ApprovalRequest r, Actor a) { decided.add("approved " + r.entityId()); }
                public void rejected(ApprovalRequest r, Actor a) { decided.add("rejected " + r.entityId()); }
            };
        }
    }
}
