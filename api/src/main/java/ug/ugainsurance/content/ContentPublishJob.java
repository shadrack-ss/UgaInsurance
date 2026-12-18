package ug.ugainsurance.content;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Publishes approved versions on their publish date (FR-S-10 "apply from a publish date"). */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class ContentPublishJob {

    private final ContentAuthoring authoring;

    ContentPublishJob(ContentAuthoring authoring) {
        this.authoring = authoring;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Africa/Kampala")
    @SchedulerLock(name = "content-publish", lockAtMostFor = "PT5M")
    void run() {
        authoring.publishDue();
    }
}
