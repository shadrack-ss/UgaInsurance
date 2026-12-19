package ug.ugainsurance.learn;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Nightly: deletes anonymous reading events older than 12 months (SRS 3.3 level 1). */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class ReadingAnalyticsCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ReadingAnalyticsCleanupJob.class);

    private final ReadingAnalytics analytics;

    ReadingAnalyticsCleanupJob(ReadingAnalytics analytics) {
        this.analytics = analytics;
    }

    @Scheduled(cron = "0 45 2 * * *", zone = "Africa/Kampala")
    @SchedulerLock(name = "reading-analytics-cleanup", lockAtMostFor = "PT10M")
    void run() {
        log.info("Reading analytics clean-up removed {} events", analytics.deleteExpired());
    }
}
