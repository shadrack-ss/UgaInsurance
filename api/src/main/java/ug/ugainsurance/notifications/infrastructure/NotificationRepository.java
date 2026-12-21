package ug.ugainsurance.notifications.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.notifications.domain.Notification;

/**
 * Reads and writes {@link Notification} rows. Finders: {@code findTop50ByClientIdAndShowInAppTrueOrderByCreatedAtDesc}, {@code
 * findByClientIdAndTemplateOrderByCreatedAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findTop50ByClientIdAndShowInAppTrueOrderByCreatedAtDesc(UUID clientId);

    List<Notification> findByClientIdAndTemplateOrderByCreatedAtDesc(UUID clientId, String template);
}
