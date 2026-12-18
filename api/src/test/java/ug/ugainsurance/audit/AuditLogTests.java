package ug.ugainsurance.audit;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.domain.AuditEvent;
import ug.ugainsurance.configuration.domain.Insurer;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The audit chain links rows, verifies, and shows a tampered row. Each test rolls back. */
@SpringBootTest
@Transactional
class AuditLogTests {

    @Autowired
    AuditLog auditLog;

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    UUID insurerId;

    @BeforeEach
    void insurer() {
        Insurer insurer = new Insurer();
        insurer.setCode("audit-" + System.nanoTime());
        insurer.setName("Audit test");
        em.persist(insurer);
        em.flush();
        insurerId = insurer.getId();
        InsurerContext.set(insurerId);
    }

    @AfterEach
    void clear() {
        InsurerContext.clear();
    }

    @Test
    void rowsAreChainedAndTheChainVerifies() {
        Actor officer = Actor.staff(UUID.randomUUID(), "claims_officer");
        AuditEvent first = auditLog.record(officer, "claim.opened", "claims", UUID.randomUUID(), Map.of("reason", "assessment"));
        AuditEvent second = auditLog.record(officer, "claim.declined", "claims", UUID.randomUUID(), Map.of("clause", "4.2", "amount", 0));
        em.flush();
        em.clear();

        assertThat(first.getPrevHash()).isNull();
        assertThat(second.getPrevHash()).isEqualTo(first.getHash());
        assertThat(auditLog.verify(insurerId)).isNull();
    }

    @Test
    void theDatabaseRefusesToEditAuditRows() {
        AuditEvent row = auditLog.record(Actor.SYSTEM, "job.run", "payments", null, null);
        em.flush();
        assertThatThrownBy(() -> jdbc.update("update audit_events set action = 'changed' where id = ?", row.getId()))
                .hasMessageContaining("append-only");
    }

    @Test
    void aTamperedRowIsFound() {
        auditLog.record(Actor.SYSTEM, "a", "x", null, null);
        AuditEvent second = auditLog.record(Actor.SYSTEM, "b", "x", null, null);
        em.flush();
        // Simulate someone with database owner rights bypassing the trigger
        jdbc.execute("alter table audit_events disable trigger audit_events_append_only");
        jdbc.update("update audit_events set action = 'forged' where id = ?", second.getId());
        jdbc.execute("alter table audit_events enable trigger audit_events_append_only");
        em.clear();

        assertThat(auditLog.verify(insurerId)).isEqualTo(second.getId());
    }
}
