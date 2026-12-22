package ug.ugainsurance.payments;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.applications.Policies.PolicyInfo;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.notifications.UgandaMsisdn;
import ug.ugainsurance.payments.PaymentViews.Breakdown;
import ug.ugainsurance.payments.PaymentViews.Instalment;
import ug.ugainsurance.payments.PaymentViews.PaymentView;
import ug.ugainsurance.payments.PaymentViews.PolicyAccount;
import ug.ugainsurance.payments.PaymentViews.PolicyRow;
import ug.ugainsurance.payments.PaymentViews.Receipt;
import ug.ugainsurance.payments.domain.Payment;
import ug.ugainsurance.payments.domain.PaymentSchedule;
import ug.ugainsurance.payments.infrastructure.PaymentRepository;
import ug.ugainsurance.payments.infrastructure.PaymentScheduleRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * Paying for a policy by mobile money (UC-03; FR-M-01 to FR-M-04; SDD 3.2.3).
 *
 * <p>Initiated → Pending → Successful, Failed (the provider said no) or Timed out (no answer in
 * 10 minutes). A timed-out payment can still turn Successful when the provider answers later;
 * the reconciliation job keeps asking for 24 hours. A retry is a new payment. Only a Successful
 * payment starts cover, and it does so in the same transaction that records the money:
 * the policy becomes active, the instalments are set out and the first is marked paid.
 */
@Service
@Transactional
public class Payments {

    private static final Logger log = LoggerFactory.getLogger(Payments.class);

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final Duration KEEP_CHECKING = Duration.ofHours(24);
    static final Duration CHECK_EVERY = Duration.ofSeconds(15);
    static final Set<String> OPEN = Set.of("initiated", "pending");
    static final Set<String> PROVIDERS = Set.of("mtn", "airtel");
    /** Mobile prefixes after +256 for each network, to catch a number paired with the wrong provider. */
    static final Map<String, Set<String>> NETWORK = Map.of("mtn", Set.of("76", "77", "78"), "airtel", Set.of("70", "74", "75"));
    private static final Map<String, Set<String>> MOVES = Map.of(
            "initiated", Set.of("pending", "failed"),
            "pending", Set.of("successful", "failed", "timed_out"),
            "timed_out", Set.of("successful", "failed"));
    private static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final PaymentRepository payments;
    private final PaymentScheduleRepository schedule;
    private final Policies policies;
    private final ClientDirectory clients;
    private final Notices notices;
    private final MobileMoney momo;
    private final CallbackSignature signature;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final SecureRandom random = new SecureRandom();

    Payments(PaymentRepository payments, PaymentScheduleRepository schedule, Policies policies, ClientDirectory clients,
             Notices notices, MobileMoney momo, CallbackSignature signature, AuditLog audit, JdbcTemplate jdbc,
             ObjectMapper json) {
        this.payments = payments;
        this.schedule = schedule;
        this.policies = policies;
        this.clients = clients;
        this.notices = notices;
        this.momo = momo;
        this.signature = signature;
        this.audit = audit;
        this.jdbc = jdbc;
        this.json = json;
    }

    // ---- client ----

    /**
     * Asks the payer's phone for the amount due (FR-M-01): the first instalment of a signed
     * policy, or the next one due. One payment at a time per policy.
     */
    public PaymentView pay(UUID clientId, UUID policyId, String provider, String phone) {
        PolicyInfo policy = policies.forClient(clientId, policyId);
        String p = provider == null ? "" : provider.trim().toLowerCase();
        if (!PROVIDERS.contains(p)) {
            throw ApiException.badRequest("invalid_provider", "Choose MTN Mobile Money or Airtel Money", "provider");
        }
        String raw = phone == null || phone.isBlank()
                ? clients.find(clientId).map(ClientDirectory.Person::phone).orElse(null) : phone;
        String payer = UgandaMsisdn.e164(raw == null ? "" : raw)
                .orElseThrow(() -> ApiException.badRequest("invalid_phone", "Enter a Ugandan mobile number such as 0772 123 456", "phone"));
        String prefix = payer.substring(4, 6);
        String other = "mtn".equals(p) ? "airtel" : "mtn";
        if (NETWORK.get(other).contains(prefix)) {
            throw ApiException.unprocessable("wrong_network", "This number is on " + label(other) + ". Choose " + label(other) + " or another number.", "phone");
        }
        Payment open = payments.findByPolicyIdAndStatusIn(policyId, OPEN).stream().findFirst().orElse(null);
        if (open != null) {
            throw new ApiException(HttpStatus.CONFLICT, "payment_in_progress",
                    "A payment is already waiting for approval on " + masked(open.getPayerPhone()) + ".");
        }
        Due due = due(policy).orElseThrow(() -> ApiException.conflict("nothing_due", "Nothing is due on this policy now"));

        Payment pay = new Payment();
        pay.setInsurerId(InsurerContext.require());
        pay.setPolicyId(policyId);
        pay.setClientId(clientId);
        pay.setPayerPhone(payer);
        pay.setAmountUgx(due.amountUgx());
        pay.setProvider(p);
        pay.setReference(reference());
        pay.setStatus("initiated");
        pay.setInitiatedAt(OffsetDateTime.now());
        try {
            pay = payments.saveAndFlush(pay);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "payment_in_progress", "A payment is already waiting for approval.");
        }
        try {
            pay.setProviderReference(momo.requestToPay(new MobileMoney.Request(pay.getReference(), p, payer, due.amountUgx())));
            pay.setStatus("pending");
        } catch (RuntimeException e) {
            log.warn("Mobile money request {} not accepted: {}", pay.getReference(), e.getMessage());
            pay.setStatus("failed");
            pay.setFailureReason("We could not reach " + label(p) + ". Try again in a minute.");
        }
        pay.setUpdatedAt(OffsetDateTime.now());
        payments.save(pay);
        audit.record(Actor.client(clientId), "payment_started", "payments", pay.getId(),
                Map.of("policy", policy.number(), "provider", p, "status", pay.getStatus()));
        return view(pay, policy);
    }

    /** The payment's status; while it waits, asks the provider now and then (status check). */
    public PaymentView get(UUID clientId, UUID paymentId) {
        Payment p = own(clientId, paymentId);
        if (("pending".equals(p.getStatus()) || "timed_out".equals(p.getStatus()))
                && (p.getLastCheckedAt() == null || p.getLastCheckedAt().isBefore(OffsetDateTime.now().minus(CHECK_EVERY)))) {
            check(p, OffsetDateTime.now());
        }
        return view(p, policies.forClient(clientId, p.getPolicyId()));
    }

    @Transactional(readOnly = true)
    public Receipt receipt(UUID clientId, UUID paymentId) {
        Payment p = own(clientId, paymentId);
        if (!"successful".equals(p.getStatus())) {
            throw ApiException.notFound("receipt_not_found", "This payment has no receipt; it was not paid");
        }
        PolicyInfo policy = policies.forClient(clientId, p.getPolicyId());
        PaymentSchedule next = schedule.findByPolicyIdOrderByDueDateAsc(p.getPolicyId()).stream()
                .filter(s -> !"paid".equals(s.getStatus())).findFirst().orElse(null);
        String name = clients.find(clientId).map(ClientDirectory.Person::fullName).orElse(null);
        return new Receipt(p.getReceiptNo(), policy.number(), policy.productTitle(), name, masked(p.getPayerPhone()),
                p.getAmountUgx(), label(p.getProvider()), p.getProviderReference(), p.getPaidAt(), policy.startDate(),
                policy.endDate(), policy.frequency(), next == null ? null : next.getDueDate(),
                next == null ? null : next.getAmountUgx());
    }

    @Transactional(readOnly = true)
    public List<PolicyRow> policies(UUID clientId) {
        return policies.forClient(clientId).stream().map(p -> new PolicyRow(p.id(), p.number(), p.productTitle(), p.category(),
                p.status(), policyLabel(p.status(), p.startDate()), p.startDate(), p.endDate(),
                due(p).map(Due::amountUgx).orElse(null))).toList();
    }

    /** A policy's money: how the premium is made up, the instalments and every payment (FR-M-04). */
    @Transactional(readOnly = true)
    public PolicyAccount account(UUID clientId, UUID policyId) {
        PolicyInfo p = policies.forClient(clientId, policyId);
        List<Payment> tried = payments.findByPolicyIdOrderByInitiatedAtDesc(policyId);
        long paid = tried.stream().filter(x -> "successful".equals(x.getStatus())).mapToLong(Payment::getAmountUgx).sum();
        Breakdown breakdown = new Breakdown(p.yearlyPremiumUgx(), p.frequency(), p.payments(), p.instalmentUgx(),
                p.totalAYearUgx(), Math.max(0, p.totalAYearUgx() - p.yearlyPremiumUgx()), paid,
                Math.max(0, p.totalAYearUgx() - paid));
        List<Instalment> rows = schedule.findByPolicyIdOrderByDueDateAsc(policyId).stream()
                .map(s -> new Instalment(s.getDueDate(), s.getAmountUgx(), s.getStatus())).toList();
        if (rows.isEmpty()) {
            rows = planned(p).stream().map(d -> new Instalment(d, p.instalmentUgx(), "due")).toList();
        }
        List<PaymentView> views = tried.stream().map(x -> view(x, p)).toList();
        Optional<Due> due = due(p);
        return new PolicyAccount(p.id(), p.number(), p.status(), policyLabel(p.status(), p.startDate()), p.productTitle(), p.category(),
                p.insuredSummary(), p.sumInsuredUgx(), p.excessUgx(), p.startDate(), p.endDate(), p.signedAt(),
                p.activatedAt(), p.applicationId(), breakdown, rows, views, due.map(Due::amountUgx).orElse(null),
                due.map(Due::dueDate).orElse(null), views.stream().filter(v -> OPEN.contains(v.status())).findFirst().orElse(null));
    }

    // ---- provider ----

    /**
     * A provider callback (EIR-02). Refused unless its signature checks out and it is recent.
     * Callbacks for a payment already settled are accepted and ignored, so the provider can
     * safely send the same one twice.
     */
    public boolean receiveCallback(String provider, String timestamp, String sig, String body) {
        if (!signature.valid(timestamp, sig, body)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "bad_signature", "The callback signature is not valid");
        }
        JsonNode n = json.readTree(body);
        String reference = text(n, "reference");
        String status = text(n, "status");
        if (reference == null || status == null) {
            throw ApiException.badRequest("invalid_callback", "A callback needs a reference and a status", "reference");
        }
        if (!"successful".equals(status) && !"failed".equals(status)) {
            return false;
        }
        Payment p = payments.lockByReference(reference).orElse(null);
        if (p == null) {
            // Real money for a reference we never issued is kept for a person to match or refund (FR-S-16), not dropped
            if ("successful".equals(status) && FinanceDesk.keepUnmatched(jdbc, provider, reference, text(n, "providerReference"),
                    n.hasNonNull("amountUgx") ? n.get("amountUgx").asLong() : null, text(n, "phone"))) {
                return false;
            }
            throw ApiException.notFound("payment_not_found", "No payment has that reference");
        }
        if (!p.getProvider().equals(provider)) {
            throw ApiException.badRequest("wrong_provider", "That payment was not made with this provider", "provider");
        }
        return InsurerContext.callAs(p.getInsurerId(), () -> {
            p.setCallbackAt(OffsetDateTime.now());
            return settle(p, status, text(n, "providerReference"), text(n, "reason"));
        });
    }

    /**
     * The reconciliation job (SDD 3.2.3): payments still waiting are asked about; after 10 minutes
     * with no answer they are marked Timed out, and timed-out ones are asked about for 24 hours.
     */
    public int reconcile() {
        OffsetDateTime now = OffsetDateTime.now();
        int changed = 0;
        for (Payment p : payments.findByStatusInAndInitiatedAtAfter(Set.of("initiated", "pending", "timed_out"), now.minus(KEEP_CHECKING))) {
            String before = p.getStatus();
            InsurerContext.callAs(p.getInsurerId(), () -> {
                check(p, now);
                return null;
            });
            if (!before.equals(p.getStatus())) {
                changed++;
            }
        }
        return changed;
    }

    /**
     * Settles money a person has matched to a policy by hand (FR-S-16): a normal successful payment, so cover starts, the
     * instalment is marked paid and the client gets a receipt exactly as if the callback had matched.
     */
    String applyMatched(UUID policyId, String provider, String providerReference, String phone, long amountUgx) {
        PolicyInfo policy = policies.find(policyId).orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
        due(policy).orElseThrow(() -> ApiException.conflict("nothing_due", "Nothing is due on this policy"));
        Payment pay = new Payment();
        pay.setInsurerId(InsurerContext.require());
        pay.setPolicyId(policyId);
        pay.setClientId(policy.clientId());
        pay.setPayerPhone(phone == null ? clients.find(policy.clientId()).map(ClientDirectory.Person::phone).orElse("+256000000000") : phone);
        pay.setAmountUgx(amountUgx);
        pay.setProvider(provider);
        pay.setReference(reference());
        pay.setStatus("pending");
        pay.setInitiatedAt(OffsetDateTime.now());
        pay = payments.saveAndFlush(pay);
        settle(pay, "successful", providerReference, null);
        return pay.getReceiptNo();
    }

    UUID lastPaymentId(String receiptNo) {
        return jdbc.queryForObject("select id from payments where receipt_no = ?", UUID.class, receiptNo);
    }

    // ---- settling ----

    private void check(Payment p, OffsetDateTime now) {
        if ("initiated".equals(p.getStatus())) {
            if (p.getInitiatedAt().isBefore(now.minus(TIMEOUT))) {
                settle(p, "failed", null, "unreachable");
            }
            return;
        }
        MobileMoney.Status s;
        try {
            s = momo.status(p.getProvider(), p.getReference());
        } catch (RuntimeException e) {
            log.warn("Status check for {} failed: {}", p.getReference(), e.getMessage());
            s = new MobileMoney.Status("pending", null, null);
        }
        p.setLastCheckedAt(now);
        if ("successful".equals(s.status()) || "failed".equals(s.status())) {
            settle(p, s.status(), s.providerReference(), s.reason());
        } else if ("pending".equals(p.getStatus()) && p.getInitiatedAt().isBefore(now.minus(TIMEOUT))) {
            move(p, "timed_out");
            p.setTimedOutAt(now);
            audit.record(Actor.SYSTEM, "payment_timed_out", "payments", p.getId(), Map.of());
        }
        payments.save(p);
    }

    /** Applies the provider's answer once. Success starts cover in this same transaction (FR-M-02). */
    private boolean settle(Payment p, String status, String providerReference, String reason) {
        if (!MOVES.getOrDefault(p.getStatus(), Set.of()).contains(status)) {
            return false;
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (providerReference != null && p.getProviderReference() == null) {
            p.setProviderReference(providerReference);
        }
        if ("failed".equals(status)) {
            move(p, "failed");
            p.setFailureReason(reason(reason, p.getProvider()));
            payments.save(p);
            audit.record(Actor.SYSTEM, "payment_failed", "payments", p.getId(), Map.of("reason", reason == null ? "unknown" : reason));
            return true;
        }
        move(p, "successful");
        p.setPaidAt(now);
        p.setReceiptNo("RCT-" + jdbc.queryForObject("select nextval('receipt_number_seq')", Long.class));
        PolicyInfo policy = policies.find(p.getPolicyId()).orElseThrow();
        boolean starting = Policies.AWAITING_PAYMENT.equals(policy.status());
        if (starting) {
            policy = policies.activate(policy.id(), LocalDate.now(KAMPALA));
            setOutInstalments(policy);
        }
        PaymentSchedule row = schedule.findByPolicyIdOrderByDueDateAsc(policy.id()).stream()
                .filter(s -> !"paid".equals(s.getStatus())).findFirst().orElse(null);
        if (row != null) {
            row.setStatus("paid");
            schedule.save(row);
            p.setPaymentSchedule(row);
        }
        // Paying what was overdue brings a policy in grace or paused back to active (FR-M-06)
        if (Set.of("grace_period", "paused").contains(policy.status())
                && schedule.findByPolicyIdOrderByDueDateAsc(policy.id()).stream().noneMatch(s -> "late".equals(s.getStatus()))) {
            policies.resume(policy.id());
        }
        payments.save(p);
        audit.record(Actor.SYSTEM, "payment_received", "payments", p.getId(), Map.of("receipt", p.getReceiptNo()));
        String phone = clients.find(p.getClientId()).map(ClientDirectory.Person::phone).orElse(p.getPayerPhone());
        // The receipt number only: no amount or names in the SMS (FR-N-04)
        boolean later = policy.startDate().isAfter(LocalDate.now(KAMPALA));
        notices.tell(p.getClientId(), phone, "payment_received",
                "UgaInsurance: payment received, receipt " + p.getReceiptNo() + "."
                        + (!starting ? "" : later ? " Your cover starts on " + policy.startDate() + "." : " Your cover is now active.") + " Open the app for details.",
                starting ? "Payment received (receipt " + p.getReceiptNo() + "). Your " + policy.productTitle()
                        + (later ? " starts on " : " is active from ") + policy.startDate() + "."
                        : "Payment received (receipt " + p.getReceiptNo() + "). Thank you.");
        return true;
    }

    private void setOutInstalments(PolicyInfo policy) {
        if (!schedule.findByPolicyIdOrderByDueDateAsc(policy.id()).isEmpty()) {
            return;
        }
        List<PaymentSchedule> rows = new ArrayList<>();
        for (LocalDate d : planned(policy)) {
            PaymentSchedule s = new PaymentSchedule();
            s.setInsurerId(InsurerContext.require());
            s.setPolicyId(policy.id());
            s.setDueDate(d);
            s.setAmountUgx(policy.instalmentUgx());
            rows.add(s);
        }
        schedule.saveAll(rows);
        schedule.flush();
    }

    private static List<LocalDate> planned(PolicyInfo p) {
        int n = Math.max(1, p.payments());
        int step = 12 / n;
        List<LocalDate> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(p.startDate().plusMonths((long) i * step));
        }
        return out;
    }

    private static void move(Payment p, String to) {
        p.setStatus(to);
        p.setUpdatedAt(OffsetDateTime.now());
    }

    // ---- helpers ----

    private record Due(long amountUgx, LocalDate dueDate) {
    }

    private Optional<Due> due(PolicyInfo p) {
        if (Policies.AWAITING_PAYMENT.equals(p.status())) {
            return Optional.of(new Due(p.instalmentUgx(), p.startDate()));
        }
        if (Set.of(Policies.ACTIVE, "grace_period", "paused").contains(p.status())) {
            return schedule.findByPolicyIdOrderByDueDateAsc(p.id()).stream()
                    .filter(s -> !"paid".equals(s.getStatus()))
                    .min(Comparator.comparing(PaymentSchedule::getDueDate))
                    .map(s -> new Due(s.getAmountUgx(), s.getDueDate()));
        }
        return Optional.empty();
    }

    private Payment own(UUID clientId, UUID paymentId) {
        return payments.findByIdAndInsurerId(paymentId, InsurerContext.require())
                .filter(p -> p.getClientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("payment_not_found", "No such payment"));
    }

    private String reference() {
        StringBuilder s = new StringBuilder("UGA");
        for (int i = 0; i < 10; i++) {
            s.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return s.toString();
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asString();
    }

    static String label(String provider) {
        return "airtel".equals(provider) ? "Airtel Money" : "MTN Mobile Money";
    }

    /** 0772 ••• 456 */
    static String masked(String e164) {
        if (e164 == null || e164.length() < 13) {
            return e164;
        }
        String local = "0" + e164.substring(4);
        return local.substring(0, 4) + " ••• " + local.substring(7);
    }

    private static String reason(String code, String provider) {
        if (code == null) {
            return label(provider) + " did not accept the payment.";
        }
        return switch (code) {
            case "declined" -> "The payment was turned down on the phone.";
            case "insufficient_funds" -> "There was not enough money on the mobile money account.";
            case "unreachable" -> "We could not reach " + label(provider) + ". Try again in a minute.";
            default -> label(provider) + " did not accept the payment.";
        };
    }

    static String statusLabel(String status) {
        return switch (status) {
            case "initiated" -> "Starting";
            case "pending" -> "Waiting for approval on the phone";
            case "successful" -> "Paid";
            case "failed" -> "Not paid";
            case "timed_out" -> "No answer yet";
            default -> status;
        };
    }

    /** A renewal paid early is active but gives no cover until its first day. */
    static String policyLabel(String status, LocalDate start) {
        if (Policies.ACTIVE.equals(status) && start.isAfter(LocalDate.now(KAMPALA))) {
            return "Paid, not started yet";
        }
        return switch (status) {
            case "awaiting_payment" -> "Waiting for the first payment";
            case "active" -> "Active";
            case "grace_period" -> "Payment overdue";
            case "paused" -> "Cover paused";
            case "cancelled" -> "Cancelled";
            case "expired" -> "Ended";
            default -> status;
        };
    }

    private PaymentView view(Payment p, PolicyInfo policy) {
        return new PaymentView(p.getId(), p.getPolicyId(), policy.number(), p.getReference(), p.getProvider(),
                label(p.getProvider()), masked(p.getPayerPhone()), p.getAmountUgx(), p.getStatus(), statusLabel(p.getStatus()),
                p.getFailureReason(), p.getReceiptNo(), p.getInitiatedAt(), p.getPaidAt(), p.getTimedOutAt(),
                "failed".equals(p.getStatus()) || "timed_out".equals(p.getStatus()),
                p.getPaymentSchedule() == null ? null : p.getPaymentSchedule().getDueDate());
    }
}
