package ug.ugainsurance.payments;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * The finance officer's view of money (FR-S-16): what came in, what failed, and money that matched no payment.
 *
 * <p>A payment that matches no client is <b>kept, never dropped</b>: the callback is recorded in
 * {@code unmatched_payment}, and a person either matches it to a policy (which then settles like any payment, with a
 * receipt) or marks it to be refunded. The amount must equal what is due on the policy, so a person cannot quietly
 * credit the wrong sum. Refunds themselves are not built: a refund-due item is a flag for finance to act on outside
 * the system, and the refund workflow with a second person above a limit comes after the deadline.
 */
@Service
@Transactional
public class FinanceDesk {

    static final String[] ROLES = {Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR};
    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    private static final Logger log = LoggerFactory.getLogger(FinanceDesk.class);

    /** How far back the failed list looks; older failures are in the CSV export. */
    static final int FAILED_DAYS = 30;

    public record Summary(long receivedThisMonthUgx, int paymentsThisMonth, long receivedLast30DaysUgx, int failedLast30Days,
                          int timedOutLast30Days, int unmatchedOpen, long unmatchedOpenUgx) {
    }

    public record Failed(UUID id, String reference, String policyNumber, String clientName, long amountUgx, String provider, String status,
                         String reason, OffsetDateTime at) {
    }

    public record Unmatched(UUID id, String provider, String reference, String providerReference, Long amountUgx, String payerPhone,
                            String status, String note, OffsetDateTime receivedAt) {
    }

    private final JdbcTemplate jdbc;
    private final Payments payments;
    private final Policies policies;
    private final ClientDirectory clients;
    private final AuditLog audit;

    FinanceDesk(JdbcTemplate jdbc, Payments payments, Policies policies, ClientDirectory clients, AuditLog audit) {
        this.jdbc = jdbc;
        this.payments = payments;
        this.policies = policies;
        this.clients = clients;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Summary summary(Actor actor) {
        Roles.require(actor, ROLES);
        UUID insurer = InsurerContext.require();
        OffsetDateTime monthStart = LocalDate.now(KAMPALA).withDayOfMonth(1).atStartOfDay(KAMPALA).toOffsetDateTime();
        OffsetDateTime since = OffsetDateTime.now().minusDays(FAILED_DAYS);
        Map<String, Object> month = jdbc.queryForMap("select coalesce(sum(amount_ugx), 0) as total, count(*) as n from payments "
                + "where insurer_id = ? and status = 'successful' and paid_at >= ?", insurer, monthStart);
        Long last30 = jdbc.queryForObject("select coalesce(sum(amount_ugx), 0) from payments where insurer_id = ? and status = 'successful' and paid_at >= ?",
                Long.class, insurer, since);
        Integer failed = jdbc.queryForObject("select count(*) from payments where insurer_id = ? and status = 'failed' and updated_at >= ?", Integer.class, insurer, since);
        Integer timedOut = jdbc.queryForObject("select count(*) from payments where insurer_id = ? and status = 'timed_out' and updated_at >= ?", Integer.class, insurer, since);
        Map<String, Object> open = jdbc.queryForMap("select count(*) as n, coalesce(sum(amount_ugx), 0) as total from unmatched_payment "
                + "where insurer_id = ? and status = 'open'", insurer);
        return new Summary(((Number) month.get("total")).longValue(), ((Number) month.get("n")).intValue(), last30 == null ? 0 : last30,
                failed == null ? 0 : failed, timedOut == null ? 0 : timedOut, ((Number) open.get("n")).intValue(), ((Number) open.get("total")).longValue());
    }

    @Transactional(readOnly = true)
    public List<Failed> failed(Actor actor) {
        Roles.require(actor, ROLES);
        return jdbc.queryForList("select p.id, p.reference, po.number, p.client_id, p.amount_ugx, p.provider, p.status, p.failure_reason, "
                + "coalesce(p.updated_at, p.initiated_at) as at from payments p join policies po on po.id = p.policy_id "
                + "where p.insurer_id = ? and p.status in ('failed', 'timed_out') and coalesce(p.updated_at, p.initiated_at) >= ? "
                + "order by at desc limit 200", InsurerContext.require(), OffsetDateTime.now().minusDays(FAILED_DAYS)).stream()
                .map(r -> new Failed((UUID) r.get("id"), (String) r.get("reference"), (String) r.get("number"),
                        clients.find((UUID) r.get("client_id")).map(ClientDirectory.Person::fullName).orElse("Client"),
                        ((Number) r.get("amount_ugx")).longValue(), (String) r.get("provider"), (String) r.get("status"),
                        (String) r.get("failure_reason"), at(r.get("at")))).toList();
    }

    @Transactional(readOnly = true)
    public List<Unmatched> unmatched(Actor actor, boolean onlyOpen) {
        Roles.require(actor, ROLES);
        return jdbc.query("select id, provider, reference, provider_reference, amount_ugx, payer_phone, status, note, received_at "
                + "from unmatched_payment where insurer_id = ? " + (onlyOpen ? "and status = 'open' " : "") + "order by received_at desc limit 200",
                (rs, i) -> new Unmatched(rs.getObject("id", UUID.class), rs.getString("provider"), rs.getString("reference"),
                        rs.getString("provider_reference"), (Long) rs.getObject("amount_ugx"), rs.getString("payer_phone"), rs.getString("status"),
                        rs.getString("note"), rs.getObject("received_at", OffsetDateTime.class)), InsurerContext.require());
    }

    /** Matches the money to a policy: it settles as a normal payment. The amount must be what is due. */
    public Unmatched match(Actor actor, UUID id, UUID policyId) {
        Roles.require(actor, ROLES);
        Map<String, Object> row = open(id);
        Policies.PolicyInfo policy = policies.find(policyId).orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
        Long amount = row.get("amount_ugx") == null ? null : ((Number) row.get("amount_ugx")).longValue();
        if (amount == null) {
            throw ApiException.conflict("no_amount", "The provider sent no amount, so this can only be marked for a refund");
        }
        if (amount != policy.instalmentUgx()) {
            throw ApiException.conflict("amount_mismatch", "The money is UGX " + String.format("%,d", amount) + " but this policy's instalment is UGX "
                    + String.format("%,d", policy.instalmentUgx()) + ". Mark it for a refund, or choose another policy.");
        }
        String receipt = payments.applyMatched(policyId, (String) row.get("provider"), (String) row.get("provider_reference"),
                (String) row.get("payer_phone"), amount);
        jdbc.update("update unmatched_payment set status = 'matched', matched_payment_id = ?, handled_by = ?, handled_at = now() where id = ?",
                payments.lastPaymentId(receipt), actor.id(), id);
        audit.record(actor, "unmatched_payment_matched", "unmatched_payment", id, Map.of("policy", policy.number(), "receipt", receipt));
        return one(id);
    }

    /** The money cannot be matched: it is flagged so it is paid back. The refund itself is made outside the system. */
    public Unmatched refer(Actor actor, UUID id, String note) {
        Roles.require(actor, ROLES);
        open(id);
        String text = note == null ? "" : note.trim();
        if (text.length() < 10 || text.length() > 500) {
            throw ApiException.badRequest("invalid_note", "Say who it is to be paid back to and why, in 10 to 500 characters", "note");
        }
        jdbc.update("update unmatched_payment set status = 'refund_due', note = ?, handled_by = ?, handled_at = now() where id = ?", text, actor.id(), id);
        audit.record(actor, "unmatched_payment_refund_due", "unmatched_payment", id, Map.of());
        return one(id);
    }

    /** Called by the callback handler: keeps real money that matched nothing. Returns false when no insurer can be told. */
    static boolean keepUnmatched(JdbcTemplate jdbc, String provider, String reference, String providerReference, Long amount, String phone) {
        List<UUID> insurers = InsurerContext.current().map(List::of).orElseGet(() -> jdbc.queryForList("select id from insurers", UUID.class));
        // Callbacks arrive without an insurer; with exactly one insurer there is no doubt whose money it is
        if (insurers.size() != 1 || !java.util.Set.of("mtn", "airtel").contains(provider)) {
            log.warn("Unmatched {} payment {} could not be kept: {} insurers", provider, reference, insurers.size());
            return false;
        }
        jdbc.update("insert into unmatched_payment (insurer_id, provider, reference, provider_reference, amount_ugx, payer_phone) values (?, ?, ?, ?, ?, ?)",
                insurers.get(0), provider, reference, providerReference, amount, phone);
        return true;
    }

    private static OffsetDateTime at(Object value) {
        return value instanceof java.sql.Timestamp t ? t.toInstant().atOffset(java.time.ZoneOffset.UTC) : (OffsetDateTime) value;
    }

    private Map<String, Object> open(UUID id) {
        Map<String, Object> row = jdbc.queryForList("select * from unmatched_payment where id = ? and insurer_id = ?", id, InsurerContext.require())
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("unmatched_not_found", "No such payment"));
        if (!"open".equals(row.get("status"))) {
            throw ApiException.conflict("invalid_state", "This was already dealt with");
        }
        return row;
    }

    private Unmatched one(UUID id) {
        return jdbc.queryForObject("select id, provider, reference, provider_reference, amount_ugx, payer_phone, status, note, received_at "
                + "from unmatched_payment where id = ?", (rs, i) -> new Unmatched(rs.getObject("id", UUID.class), rs.getString("provider"),
                rs.getString("reference"), rs.getString("provider_reference"), (Long) rs.getObject("amount_ugx"), rs.getString("payer_phone"),
                rs.getString("status"), rs.getString("note"), rs.getObject("received_at", OffsetDateTime.class)), id);
    }
}
