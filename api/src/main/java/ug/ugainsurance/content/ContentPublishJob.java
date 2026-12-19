package ug.ugainsurance.content;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Publishes approved content versions and product changes on their publish date (FR-S-10). */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class ContentPublishJob {

    private final ContentAuthoring authoring;
    private final ProductChanges productChanges;

    ContentPublishJob(ContentAuthoring authoring, ProductChanges productChanges) {
        this.authoring = authoring;
        this.productChanges = productChanges;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Africa/Kampala")
    @SchedulerLock(name = "content-publish", lockAtMostFor = "PT5M")
    void run() {
        authoring.publishDue();
        productChanges.publishDue();
    }
}
