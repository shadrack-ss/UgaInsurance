package ug.ugainsurance.learn.infrastructure;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.learn.domain.CardViewEvent;

/**
 * Reads and writes {@link CardViewEvent} rows. Finders: {@code deleteOlderThan}, {@code countByDeviceRandomId}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface CardViewEventRepository extends JpaRepository<CardViewEvent, UUID> {

    @Modifying
    @Query("delete from CardViewEvent e where e.viewedAt < :before")
    int deleteOlderThan(OffsetDateTime before);

    long countByDeviceRandomId(String deviceRandomId);
}
