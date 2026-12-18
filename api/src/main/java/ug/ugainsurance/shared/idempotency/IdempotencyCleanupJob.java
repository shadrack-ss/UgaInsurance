package ug.ugainsurance.shared.idempotency;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Daily: drops stored Idempotency-Key responses older than 24 hours (SDD 3.5). */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class IdempotencyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanupJob.class);

    private final IdempotencyStore store;

    IdempotencyCleanupJob(IdempotencyStore store) {
        this.store = store;
    }

    @Scheduled(cron = "${ugainsurance.jobs.idempotency-cleanup-cron:0 30 2 * * *}", zone = "Africa/Kampala")
    @SchedulerLock(name = "idempotency-cleanup", lockAtMostFor = "PT10M")
    void run() {
        int removed = store.deleteExpired();
        log.info("Idempotency clean-up removed {} expired keys", removed);
    }
}
