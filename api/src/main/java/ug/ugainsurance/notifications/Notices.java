package ug.ugainsurance.notifications;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ug.ugainsurance.notifications.domain.Notification;
import ug.ugainsurance.notifications.infrastructure.NotificationRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * Tells a client something by SMS and in the app (FR-P-11, FR-N-01). Messages say only that
 * something changed and to open the app: never names of beneficiaries, ID numbers, health
 * details or amounts (FR-P-14, FR-N-04). The SMS leaves only after the change commits; the
 * retry queue (twice within an hour, NFR-R-03) comes with the notifications work on Day 8.
 */
@Service
public class Notices {

    private static final Logger log = LoggerFactory.getLogger(Notices.class);

    public record InApp(UUID id, String template, String body, OffsetDateTime at, boolean read) {
    }

    private final NotificationRepository notifications;
    private final SmsSender sms;
    private final JdbcTemplate jdbc;

    Notices(NotificationRepository notifications, SmsSender sms, JdbcTemplate jdbc) {
        this.notifications = notifications;
        this.sms = sms;
        this.jdbc = jdbc;
    }

    @Transactional
    public void tell(UUID clientId, String phone, String template, String smsText, String inAppText) {
        UUID insurer = InsurerContext.require();
        notifications.save(row(insurer, clientId, "in_app", template, inAppText, true));
        Notification text = notifications.save(row(insurer, clientId, "sms", template, smsText, false));
        UUID id = text.getId();
        Runnable send = () -> {
            try {
                SmsSender.Outcome o = sms.send(phone, smsText, null);
                jdbc.update("update notifications set status = 'sent', attempts = attempts + 1, last_attempt_at = now(), "
                        + "sent_at = now(), provider_message_id = ? where id = ?", o.providerMessageId(), id);
            } catch (RuntimeException e) {
                log.warn("SMS for notice {} not sent: {}", template, e.getMessage());
                jdbc.update("update notifications set status = 'failed', attempts = attempts + 1, last_attempt_at = now() where id = ?", id);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    @Transactional(readOnly = true)
    public List<InApp> inApp(UUID clientId) {
        return notifications.findTop50ByClientIdAndShowInAppTrueOrderByCreatedAtDesc(clientId).stream()
                .map(n -> new InApp(n.getId(), n.getTemplate(), n.getBody(), n.getCreatedAt(), n.getReadAt() != null))
                .toList();
    }

    private static Notification row(UUID insurer, UUID client, String channel, String template, String body, boolean inApp) {
        Notification n = new Notification();
        n.setInsurerId(insurer);
        n.setClientId(client);
        n.setChannel(channel);
        n.setTemplate(template);
        n.setBody(body);
        n.setShowInApp(inApp);
        if (inApp) {
            n.setStatus("delivered");
        }
        return n;
    }
}
