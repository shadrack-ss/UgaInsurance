package ug.ugainsurance.notifications;

import java.util.List;
import java.util.Map;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * An SMS that failed is tried again twice within the hour (5 minutes, then 15 minutes after the
 * last try), then left as failed: the same message is already in the client's app (FR-N-04,
 * NFR-R-03). Run every minute.
 */
@Component
public class SmsRetry {

    private static final Logger log = LoggerFactory.getLogger(SmsRetry.class);
    /**
     * The first send and two retries (NFR-R-03). It matches the check on {@code notifications.attempts}
     * (0 to 3), so the database refuses a fourth.
     */
    static final int MAX_ATTEMPTS = 3;

    private final JdbcTemplate jdbc;
    private final SmsSender sms;

    SmsRetry(JdbcTemplate jdbc, SmsSender sms) {
        this.jdbc = jdbc;
        this.sms = sms;
    }

    /** Tries each due message once more; returns how many were sent. */
    public int run() {
        List<Map<String, Object>> due = jdbc.queryForList("""
                select n.id, n.body, c.phone from notifications n join clients c on c.id = n.client_id
                where n.channel = 'sms' and n.status = 'failed' and n.attempts < ?
                  and n.created_at > now() - interval '1 hour'
                  and n.last_attempt_at <= now() - (case when n.attempts = 1 then interval '5 minutes' else interval '15 minutes' end)
                order by n.created_at limit 200""", MAX_ATTEMPTS);
        int sent = 0;
        for (Map<String, Object> row : due) {
            try {
                SmsSender.Outcome o = sms.send((String) row.get("phone"), (String) row.get("body"), null);
                jdbc.update("update notifications set status = 'sent', attempts = attempts + 1, last_attempt_at = now(), "
                        + "sent_at = now(), provider_message_id = ? where id = ?", o.providerMessageId(), row.get("id"));
                sent++;
            } catch (RuntimeException e) {
                log.warn("SMS retry for notice {} failed: {}", row.get("id"), e.getMessage());
                jdbc.update("update notifications set attempts = attempts + 1, last_attempt_at = now() where id = ?", row.get("id"));
            }
        }
        return sent;
    }

    @Component
    @ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {

        private final SmsRetry retry;

        Job(SmsRetry retry) {
            this.retry = retry;
        }

        @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
        @SchedulerLock(name = "sms-retry", lockAtMostFor = "PT5M")
        void run() {
            retry.run();
        }
    }
}
