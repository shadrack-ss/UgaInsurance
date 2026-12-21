package ug.ugainsurance.staff;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * The audit log screen's data (FR-S-06): search by action, kind of record, person and dates, and a check that
 * the chain is unbroken. Read-only for everyone: the log is append-only and there is no way to change it here.
 * Staff names are added from the staff directory, so the screen shows people, not IDs.
 *
 * <p>Only the compliance officer and administrators may read it, because details carry the reasons staff gave
 * for opening records and declining claims.
 */
@Service
@Transactional(readOnly = true)
public class AuditSearch {

    static final String[] ROLES = {Roles.COMPLIANCE_OFFICER, Roles.ADMINISTRATOR};
    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");

    public record Line(long seq, String action, String actor, String role, String entity, UUID entityId, Map<String, Object> details,
                       OffsetDateTime at) {
    }

    public record Page(List<Line> lines, Long next) {
    }

    public record Chain(boolean intact, UUID firstBadRow) {
    }

    private final AuditLog audit;
    private final StaffDirectory staff;

    AuditSearch(AuditLog audit, StaffDirectory staff) {
        this.audit = audit;
        this.staff = staff;
    }

    /** Dates are whole days in Kampala: from the start of {@code from} to the end of {@code to}. */
    public Page search(Actor actor, String action, String entity, UUID actorId, UUID entityId, LocalDate from, LocalDate to, Long before) {
        Roles.require(actor, ROLES);
        List<AuditLog.Found> found = audit.search(action, entity, actorId, entityId,
                from == null ? null : from.atStartOfDay(KAMPALA).toOffsetDateTime(),
                to == null ? null : to.plusDays(1).atStartOfDay(KAMPALA).toOffsetDateTime(), before);
        Map<UUID, StaffDirectory.Person> people = staff.findAll(found.stream().filter(f -> "staff".equals(f.actorType()))
                .map(AuditLog.Found::actorId).filter(java.util.Objects::nonNull).toList());
        List<Line> lines = found.stream().map(f -> new Line(f.seq(), f.action(), who(f, people), f.role(), f.entity(), f.entityId(),
                f.details(), f.at())).toList();
        return new Page(lines, found.size() == AuditLog.PAGE ? found.get(found.size() - 1).seq() : null);
    }

    /** Recomputes the whole chain for this insurer; a changed row would show here (SDD 5.2.4). */
    public Chain verify(Actor actor) {
        Roles.require(actor, ROLES);
        UUID bad = audit.verify(InsurerContext.require());
        return new Chain(bad == null, bad);
    }

    private static String who(AuditLog.Found f, Map<UUID, StaffDirectory.Person> people) {
        if ("system".equals(f.actorType())) {
            return "System";
        }
        if ("client".equals(f.actorType())) {
            return "Client";
        }
        StaffDirectory.Person p = f.actorId() == null ? null : people.get(f.actorId());
        return p == null ? "Staff" : p.name();
    }
}
