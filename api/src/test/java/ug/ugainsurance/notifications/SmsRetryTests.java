package ug.ugainsurance.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A text that failed is tried twice more within the hour, 5 and then 15 minutes after the last try, and
 * then left to the in-app copy (SRS FR-N-03). Uses the local database and the mock SMS outbox.
 */
@SpringBootTest(properties = {"ugainsurance.sms.egosms.username=", "ugainsurance.jobs.enabled=false"})
class SmsRetryTests {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SmsRetry retry;

    UUID insurer;
    UUID client;

    @BeforeEach
    void setUp() {
        insurer = jdbc.queryForObject("select id from insurers where code = 'demo'", UUID.class);
        client = jdbc.queryForObject("insert into clients (insurer_id, phone, first_name, surname, pin_hash, status) "
                + "values (?, ?, 'Test', 'Client', 'x', 'active') returning id", UUID.class, insurer,
                "+25677" + (1_000_000 + ThreadLocalRandom.current().nextInt(8_999_999)));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from notifications where client_id = ?", client);
        jdbc.update("delete from clients where id = ?", client);
    }

    private UUID failed(int attempts, String lastTry, String createdAgo) {
        return jdbc.queryForObject("insert into notifications (insurer_id, client_id, channel, template, body, status, attempts, "
                + "last_attempt_at, created_at, show_in_app) values (?, ?, 'sms', 'test', 'Hello', 'failed', ?, now() - ?::interval, "
                + "now() - ?::interval, true) returning id", UUID.class, insurer, client, attempts, lastTry, createdAgo);
    }

    private String status(UUID id) {
        return jdbc.queryForObject("select status || ':' || attempts from notifications where id = ?", String.class, id);
    }

    @Test
    void theFirstRetryWaitsFiveMinutes() {
        UUID tooSoon = failed(1, "2 minutes", "3 minutes");
        retry.run();
        assertThat(status(tooSoon)).isEqualTo("failed:1");
        jdbc.update("update notifications set last_attempt_at = now() - interval '6 minutes' where id = ?", tooSoon);
        retry.run();
        assertThat(status(tooSoon)).isEqualTo("sent:2");
    }

    @Test
    void theSecondRetryWaitsFifteenMinutesAndThereIsNoThird() {
        UUID id = failed(2, "10 minutes", "40 minutes");
        retry.run();
        assertThat(status(id)).isEqualTo("failed:2");
        jdbc.update("update notifications set last_attempt_at = now() - interval '16 minutes' where id = ?", id);
        retry.run();
        assertThat(status(id)).isEqualTo("sent:3");
        UUID spent = failed(3, "1 hour", "50 minutes");
        retry.run();
        assertThat(status(spent)).isEqualTo("failed:3");
    }

    @Test
    void aTextOlderThanAnHourIsLeftToTheAppCopy() {
        UUID old = failed(1, "20 minutes", "2 hours");
        retry.run();
        assertThat(status(old)).isEqualTo("failed:1");
    }
}
