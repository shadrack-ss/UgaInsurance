package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.Quote;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.QuoteRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * Quoted or Confirmed → Expired once the quote's validity date has passed unsigned (SDD 3.2.2,
 * FR-P-04). A signed quote never expires: it is the contract.
 */
@Component
class QuoteExpiry {

    private final ApplicationRepository applications;
    private final QuoteRepository quotes;
    private final ApplicationStates states;

    QuoteExpiry(ApplicationRepository applications, QuoteRepository quotes, ApplicationStates states) {
        this.applications = applications;
        this.quotes = quotes;
        this.states = states;
    }

    @Transactional
    public int expireDue() {
        int n = 0;
        List<Application> due = new ArrayList<>(applications.findByStatus(ApplicationStates.QUOTED));
        due.addAll(applications.findByStatus(ApplicationStates.CONFIRMED));
        for (Application a : due) {
            Quote q = quotes.findByApplicationIdOrderByCreatedAtDesc(a.getId()).stream()
                    .filter(x -> "issued".equals(x.getStatus()) || "confirmed".equals(x.getStatus())).findFirst().orElse(null);
            if (q == null || !q.getValidUntil().isBefore(LocalDate.now())) {
                continue;
            }
            InsurerContext.callAs(a.getInsurerId(), () -> {
                q.setStatus("expired");
                quotes.save(q);
                a.setUpdatedAt(OffsetDateTime.now());
                states.move(a, ApplicationStates.EXPIRED, Actor.SYSTEM, "quote_expired", null);
                return applications.save(a);
            });
            n++;
        }
        return n;
    }

    @Component
    @ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {

        private final QuoteExpiry expiry;

        Job(QuoteExpiry expiry) {
            this.expiry = expiry;
        }

        @Scheduled(cron = "0 5 * * * *", zone = "Africa/Kampala")
        @SchedulerLock(name = "quote-expiry", lockAtMostFor = "PT10M")
        void run() {
            expiry.expireDue();
        }
    }
}
