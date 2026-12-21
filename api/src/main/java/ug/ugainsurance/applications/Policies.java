package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.applications.ApplicationViews.FrequencyOption;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.Policy;
import ug.ugainsurance.applications.domain.Quote;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.BeneficiaryRepository;
import ug.ugainsurance.applications.infrastructure.PolicyRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * What other modules may know about a signed policy, and the one way to start its cover
 * (FR-M-02): payments call {@link #activate} inside the transaction that records the money.
 */
@Service
@Transactional
public class Policies {

    /**
     * The policy exists from signing but gives no cover until the first payment is confirmed (FR-M-02).
     */
    public static final String AWAITING_PAYMENT = "awaiting_payment";
    public static final String ACTIVE = "active";

    /** A policy and the figures it was signed with. */
    public record PolicyInfo(UUID id, String number, String status, UUID clientId, UUID applicationId, UUID productId,
                             String productTitle, String category, String insuredSummary, String frequency,
                             long instalmentUgx, int payments, long yearlyPremiumUgx, long totalAYearUgx,
                             long sumInsuredUgx, long excessUgx, LocalDate startDate, LocalDate endDate,
                             OffsetDateTime activatedAt, OffsetDateTime signedAt, UUID contentVersionId) {
    }

    /** What the jobs need to know about a policy; the job sets the insurer before calling anything else. */
    public record PolicyRef(UUID id, UUID insurerId, UUID clientId, UUID productId, String number, String status,
                            LocalDate graceUntil, OffsetDateTime pausedAt) {
    }

    private final PolicyRepository policies;
    private final BeneficiaryRepository beneficiaries;
    private final ApplicationRepository applications;
    private final ApplicationStates states;
    private final PublishedContent content;
    private final AuditLog audit;

    Policies(PolicyRepository policies, BeneficiaryRepository beneficiaries, ApplicationRepository applications,
             ApplicationStates states, PublishedContent content, AuditLog audit) {
        this.policies = policies;
        this.beneficiaries = beneficiaries;
        this.applications = applications;
        this.states = states;
        this.content = content;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PolicyInfo> forClient(UUID clientId) {
        return policies.findByClientIdOrderByCreatedAtDesc(clientId).stream()
                .filter(p -> p.getInsurerId().equals(InsurerContext.require()))
                .map(this::info).toList();
    }

    /** The client's own policy, or 404. */
    @Transactional(readOnly = true)
    public PolicyInfo forClient(UUID clientId, UUID policyId) {
        return find(policyId).filter(p -> p.clientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
    }

    /** The people named to receive the payout, frozen when the policy was signed (FR-P-14). */
    @Transactional(readOnly = true)
    public List<ApplicationViews.Beneficiary> beneficiaries(UUID policyId) {
        return policies.findByIdAndInsurerId(policyId, InsurerContext.require())
                .map(p -> beneficiaries.findByApplicationIdOrderByCreatedAtAsc(p.getConfirmation().getQuote().getApplication().getId())
                        .stream().map(b -> new ApplicationViews.Beneficiary(b.getId(), b.getFirstName(), b.getMiddleName(),
                                b.getSurname(), b.getRelationship(), b.getPhone(), b.getSharePercent())).toList())
                .orElse(List.of());
    }

    @Transactional(readOnly = true)
    public Optional<PolicyInfo> find(UUID policyId) {
        return policies.findByIdAndInsurerId(policyId, InsurerContext.require()).map(this::info);
    }

    /**
     * Starts cover once the first payment is confirmed (FR-M-02): the policy becomes active and
     * the application moves to Active. Cover runs a year from the day it starts; if the money
     * arrives after the planned start, cover starts on the day it was paid.
     */
    public PolicyInfo activate(UUID policyId, LocalDate paidOn) {
        Policy p = policies.findByIdAndInsurerId(policyId, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
        if (!AWAITING_PAYMENT.equals(p.getStatus())) {
            return info(p);
        }
        if (p.getStartDate().isBefore(paidOn)) {
            p.setStartDate(paidOn);
            p.setEndDate(paidOn.plusYears(1).minusDays(1));
        }
        OffsetDateTime now = OffsetDateTime.now();
        p.setStatus(ACTIVE);
        p.setActivatedAt(now);
        p.setUpdatedAt(now);
        policies.save(p);
        Application a = p.getConfirmation().getQuote().getApplication();
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.ACTIVE, Actor.SYSTEM, "policy_activated", null);
        applications.save(a);
        audit.record(Actor.SYSTEM, "policy_activated", "policies", p.getId(), Map.of("number", p.getNumber()));
        return info(p);
    }

    /** Policies in a state across all insurers, for the instalment job (FR-M-06). */
    @Transactional(readOnly = true)
    public List<PolicyRef> withStatus(String status) {
        return policies.findByStatus(status).stream().map(Policies::ref).toList();
    }

    /** A missed instalment: cover continues through a grace period (FR-M-06). */
    public void enterGrace(UUID policyId, LocalDate until) {
        Policy p = mine(policyId);
        if (ACTIVE.equals(p.getStatus())) {
            p.setStatus("grace_period");
            p.setGraceUntil(until);
            p.setUpdatedAt(OffsetDateTime.now());
            policies.save(p);
            audit.record(Actor.SYSTEM, "policy_grace_started", "policies", p.getId(), Map.of("until", until.toString()));
        }
    }

    /** The grace period ended unpaid: cover is paused (FR-M-06). */
    public void pause(UUID policyId) {
        Policy p = mine(policyId);
        if ("grace_period".equals(p.getStatus())) {
            p.setStatus("paused");
            p.setPausedAt(OffsetDateTime.now());
            p.setUpdatedAt(OffsetDateTime.now());
            policies.save(p);
            audit.record(Actor.SYSTEM, "policy_paused", "policies", p.getId(), Map.of());
        }
    }

    /** Everything overdue is paid: cover is back to normal. */
    public void resume(UUID policyId) {
        Policy p = mine(policyId);
        if ("grace_period".equals(p.getStatus()) || "paused".equals(p.getStatus())) {
            p.setStatus(ACTIVE);
            p.setGraceUntil(null);
            p.setPausedAt(null);
            p.setUpdatedAt(OffsetDateTime.now());
            policies.save(p);
            audit.record(Actor.SYSTEM, "policy_resumed", "policies", p.getId(), Map.of());
        }
    }

    /** Ends the policy once a second staff member has agreed (SDD 2.6); see PolicyCancellation. */
    void cancel(UUID policyId, String reason, Actor by) {
        Policy p = mine(policyId);
        OffsetDateTime now = OffsetDateTime.now();
        p.setStatus("cancelled");
        p.setCancelledAt(now);
        p.setCancelReason(reason);
        p.setUpdatedAt(now);
        policies.save(p);
        audit.record(by, "policy_cancelled", "policies", p.getId(), Map.of());
    }

    private Policy mine(UUID policyId) {
        return policies.findByIdAndInsurerId(policyId, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
    }

    private static PolicyRef ref(Policy p) {
        return new PolicyRef(p.getId(), p.getInsurerId(), p.getClientId(), p.getProductId(), p.getNumber(), p.getStatus(),
                p.getGraceUntil(), p.getPausedAt());
    }

    private PolicyInfo info(Policy p) {
        Quote q = p.getConfirmation().getQuote();
        FrequencyOption f = Signing.option(q, p.getFrequency());
        PublishedContent.ProductTerms terms = content.terms(p.getProductId()).orElse(null);
        return new PolicyInfo(p.getId(), p.getNumber(), p.getStatus(), p.getClientId(), q.getApplication().getId(),
                p.getProductId(), terms == null ? "Cover" : terms.title(), terms == null ? null : terms.category(),
                q.getInsuredSummary(), p.getFrequency(), f == null ? q.getPremiumUgx() : f.instalmentUgx(),
                f == null ? 1 : f.payments(), q.getPremiumUgx(), f == null ? q.getPremiumUgx() : f.totalUgx(),
                q.getSumInsuredUgx(), q.getExcessUgx(), p.getStartDate(), p.getEndDate(), p.getActivatedAt(),
                p.getConfirmation().getSignedAt(), p.getContentVersionId());
    }
}
