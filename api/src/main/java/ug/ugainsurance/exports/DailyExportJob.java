package ug.ugainsurance.exports;

import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ug.ugainsurance.shared.tenant.InsurerContext;

/** Writes the daily core-system export for every insurer at 02:00 Kampala, when a folder is configured (EIR-05). */
@Component
@ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
class DailyExportJob {

    private final CoreExports exports;
    private final JdbcTemplate jdbc;

    DailyExportJob(CoreExports exports, JdbcTemplate jdbc) {
        this.exports = exports;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "Africa/Kampala")
    @SchedulerLock(name = "core-export", lockAtMostFor = "PT30M")
    void run() {
        for (UUID insurer : jdbc.queryForList("select id from insurers", UUID.class)) {
            InsurerContext.callAs(insurer, exports::writeDaily);
        }
    }
}
