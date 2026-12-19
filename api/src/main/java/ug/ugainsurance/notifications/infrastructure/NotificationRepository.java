package ug.ugainsurance.notifications.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.notifications.domain.Notification;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findTop50ByClientIdAndShowInAppTrueOrderByCreatedAtDesc(UUID clientId);

    List<Notification> findByClientIdAndTemplateOrderByCreatedAtDesc(UUID clientId, String template);
}
