package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.Beneficiary;
import ug.ugainsurance.applications.domain.Policy;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.BeneficiaryRepository;
import ug.ugainsurance.applications.infrastructure.PolicyRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * Renewals (FR-M-07; SDD 3.7.4 ii). Each day, a policy that ends within {@value #OPEN_DAYS_BEFORE}
 * days gets a renewal application in the underwriters' queue, carrying over the answers and
 * beneficiaries and using the product's current wording. That leaves 15 days to quote before the
 * client is due the offer, 30 days before cover ends. A person sets the price: every quote is
 * issued by an underwriter. Policies whose year is over are marked ended.
 */
@Component
public class RenewalOffers {

    static final int OPEN_DAYS_BEFORE = 45;
    private static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");

    private final PolicyRepository policies;
    private final ApplicationRepository applications;
    private final BeneficiaryRepository beneficiaries;
    private final ApplicationStates states;
    private final PublishedContent content;
    private final AuditLog audit;

    RenewalOffers(PolicyRepository policies, ApplicationRepository applications, BeneficiaryRepository beneficiaries,
                  ApplicationStates states, PublishedContent content, AuditLog audit) {
        this.policies = policies;
        this.applications = applications;
        this.beneficiaries = beneficiaries;
        this.states = states;
        this.content = content;
        this.audit = audit;
    }

    /** What one run did, for the tests. */
    public record Result(int opened, int ended) {
    }

    @Transactional
    public Result run() {
        LocalDate today = LocalDate.now(KAMPALA);
        int opened = 0;
        for (Policy p : policies.findByStatusInAndEndDateBetween(Set.of(Policies.ACTIVE, "grace_period"), today,
                today.plusDays(OPEN_DAYS_BEFORE))) {
            opened += InsurerContext.callAs(p.getInsurerId(), () -> open(p)) ? 1 : 0;
        }
        List<Policy> over = policies.findByStatusAndEndDateBefore(Policies.ACTIVE, today);
        for (Policy p : over) {
            InsurerContext.callAs(p.getInsurerId(), () -> {
                p.setStatus("expired");
                p.setUpdatedAt(OffsetDateTime.now());
                audit.record(Actor.SYSTEM, "policy_ended", "policies", p.getId(), Map.of());
                return policies.save(p);
            });
        }
        return new Result(opened, over.size());
    }

    private boolean open(Policy p) {
        if (applications.existsByRenewsPolicyId(p.getId())) {
            return false;
        }
        PublishedContent.ProductTerms product = content.terms(p.getProductId())
                .filter(t -> t.active() && t.publishedVersionId() != null).orElse(null);
        // One open application per client and product: if they already have one, try again tomorrow
        if (product == null || !applications.findOpen(p.getClientId(), p.getProductId(), ApplicationStates.OPEN).isEmpty()) {
            return false;
        }
        Application last = p.getConfirmation().getQuote().getApplication();
        OffsetDateTime now = OffsetDateTime.now();
        Application a = new Application();
        a.setInsurerId(p.getInsurerId());
        a.setClientId(p.getClientId());
        a.setProductId(p.getProductId());
        a.setContentVersionId(product.publishedVersionId());
        a.setRenewsPolicyId(p.getId());
        a.setAnswers(new java.util.LinkedHashMap<>(last.getAnswers()));
        a.setHealthAnswersEnc(last.getHealthAnswersEnc());
        a.setHasHealth(last.getHasHealth());
        a.setStatus(ApplicationStates.SUBMITTED);
        a.setSubmittedAt(now);
        a.setUpdatedAt(now);
        a = applications.saveAndFlush(a);
        states.record(a, null, ApplicationStates.SUBMITTED, Actor.SYSTEM, "renewal_opened");
        for (Beneficiary b : beneficiaries.findByApplicationIdOrderByCreatedAtAsc(last.getId())) {
            Beneficiary copy = new Beneficiary();
            copy.setInsurerId(a.getInsurerId());
            copy.setApplication(a);
            copy.setFirstName(b.getFirstName());
            copy.setMiddleName(b.getMiddleName());
            copy.setSurname(b.getSurname());
            copy.setRelationship(b.getRelationship());
            copy.setPhone(b.getPhone());
            copy.setSharePercent(b.getSharePercent());
            beneficiaries.save(copy);
        }
        return true;
    }

    @Component
    @ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {

        private final RenewalOffers renewals;

        Job(RenewalOffers renewals) {
            this.renewals = renewals;
        }

        @Scheduled(cron = "0 40 6 * * *", zone = "Africa/Kampala")
        @SchedulerLock(name = "renewals", lockAtMostFor = "PT15M")
        void run() {
            renewals.run();
        }
    }
}
