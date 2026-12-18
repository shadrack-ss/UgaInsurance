package ug.ugainsurance.notifications;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ug.ugainsurance.notifications.sms.MockSmsGateway;
import ug.ugainsurance.notifications.sms.SmsGateway;
import ug.ugainsurance.notifications.sms.SmsProperties;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The one way the application sends an SMS. Decides whether a message may really leave, and
 * through which gateway (rules from Mama Care's sms-policy):
 *
 * <ul>
 *   <li><b>mock</b> — no EgoSMS credentials: everything goes to the in-memory outbox.</li>
 *   <li><b>demo-blocked</b> — credentials set, demo environment, no allow-list: nothing real is
 *       sent, so made-up numbers are never texted.</li>
 *   <li><b>live</b> — real SMS; in a demo environment only to allow-listed numbers, the rest go to
 *       the outbox.</li>
 * </ul>
 *
 * The queue, retries (twice within 1 hour, NFR-R-03) and the content rules of FR-N-04 come with
 * the notifications work; this class sends one message now.
 */
public class SmsSender {

    private static final Logger log = LoggerFactory.getLogger(SmsSender.class);

    public enum Mode { MOCK, DEMO_BLOCKED, LIVE }

    /** What happened to one message. */
    public record Outcome(boolean sentForReal, String providerMessageId, Double cost) {
    }

    private final SmsProperties properties;
    private final Optional<SmsGateway> live;
    private final MockSmsGateway mock;
    private final Set<String> allowlist;

    public SmsSender(SmsProperties properties, Optional<SmsGateway> live, MockSmsGateway mock) {
        this.properties = properties;
        this.live = live;
        this.mock = mock;
        this.allowlist = properties.allowlist().stream()
                .map(UgandaMsisdn::normalize)
                .flatMap(Optional::stream)
                .collect(Collectors.toUnmodifiableSet());
    }

    public Mode mode() {
        if (live.isEmpty()) {
            return Mode.MOCK;
        }
        if (properties.demoEnvironment() && allowlist.isEmpty()) {
            return Mode.DEMO_BLOCKED;
        }
        return Mode.LIVE;
    }

    /** For /actuator/info: how SMS is set up, without any credential. */
    public String status() {
        Mode mode = mode();
        if (mode == Mode.LIVE && properties.demoEnvironment()) {
            return "live (allow-list of " + allowlist.size() + ")";
        }
        return mode.name().toLowerCase().replace('_', '-');
    }

    /** Whether a real SMS may go to this number now. */
    public boolean mayReach(String msisdn) {
        if (mode() != Mode.LIVE) {
            return false;
        }
        return !properties.demoEnvironment() || allowlist.contains(msisdn);
    }

    /**
     * Sends one message, or keeps it in the mock outbox when it may not leave.
     *
     * @param phone    any Ugandan format; refused when it is not a valid mobile number
     * @param senderId the insurer's approved sender name, or null for the default
     * @throws IllegalArgumentException      for a number that is not a Ugandan mobile
     * @throws SmsSendException             when the gateway refuses (the reason never includes the text)
     */
    public Outcome send(String phone, String message, String senderId) {
        String msisdn = UgandaMsisdn.normalize(phone)
                .orElseThrow(() -> new IllegalArgumentException("Not a Ugandan mobile number"));
        if (mayReach(msisdn)) {
            SmsGateway.SmsResult result = live.orElseThrow().send(msisdn, message, senderId);
            log.info("SMS sent to {} via EgoSMS, cost {}", msisdn, result.cost());
            return new Outcome(true, result.providerMessageId(), result.cost());
        }
        SmsGateway.SmsResult result = mock.send(msisdn, message, senderId);
        log.info("SMS to {} kept in the mock outbox ({})", msisdn, status());
        return new Outcome(false, result.providerMessageId(), null);
    }
}
