package ug.ugainsurance.shared.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.shared.domain.IdempotencyKey;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link IdempotencyKey} rows. Finders: {@code findByOwnerTypeAndOwnerIdAndKey}, {@code deleteExpired}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    Optional<IdempotencyKey> findByOwnerTypeAndOwnerIdAndKey(String ownerType, UUID ownerId, String key);

    @Modifying
    @Query("delete from IdempotencyKey k where k.expiresAt < :now")
    int deleteExpired(OffsetDateTime now);
}
