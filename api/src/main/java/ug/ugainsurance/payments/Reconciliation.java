package ug.ugainsurance.payments;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every minute: asks the provider about payments with no answer, times them out after
 * 10 minutes, and keeps checking timed-out ones for 24 hours (SDD 3.2.3, NFR-R-04).
 */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class Reconciliation {

    private final Payments payments;

    Reconciliation(Payments payments) {
        this.payments = payments;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    @SchedulerLock(name = "payment-reconciliation", lockAtMostFor = "PT5M")
    void run() {
        payments.reconcile();
    }
}
