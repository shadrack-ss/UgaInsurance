package ug.ugainsurance.notifications.sms;

import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Keeps messages in memory instead of sending them (no credentials, tests, demo numbers off the
 * allow-list). The last 50 can be read on the dev outbox endpoint, so sign-in codes can be used
 * locally. Nothing is written to the logs.
 */
public class MockSmsGateway implements SmsGateway {

    public record Sent(String msisdn, String message, String senderId, OffsetDateTime at) {
    }

    /**
     * How many messages the in-memory outbox keeps: enough to read the code just sent while testing, small enough
     * that a dev server left running all week does not grow.
     */
    private static final int KEEP = 50;
    private final Deque<Sent> outbox = new ArrayDeque<>();

    @Override
    public synchronized SmsResult send(String msisdn, String message, String senderId) {
        outbox.addFirst(new Sent(msisdn, message, senderId, OffsetDateTime.now()));
        while (outbox.size() > KEEP) {
            outbox.removeLast();
        }
        return new SmsResult("mock-" + UUID.randomUUID(), 0.0);
    }

    /** Newest first. */
    public synchronized List<Sent> outbox() {
        return List.copyOf(outbox);
    }

    public synchronized void clear() {
        outbox.clear();
    }
}
