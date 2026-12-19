package ug.ugainsurance.learn.infrastructure;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.learn.domain.CardViewEvent;

public interface CardViewEventRepository extends JpaRepository<CardViewEvent, UUID> {

    @Modifying
    @Query("delete from CardViewEvent e where e.viewedAt < :before")
    int deleteOlderThan(OffsetDateTime before);

    long countByDeviceRandomId(String deviceRandomId);
}
