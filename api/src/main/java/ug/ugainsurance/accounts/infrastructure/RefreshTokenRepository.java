package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.accounts.domain.RefreshToken;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link RefreshToken} rows. Finders: {@code findByTokenHash}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :at where t.client.id = :clientId and t.revokedAt is null")
    int revokeAllForClient(UUID clientId, OffsetDateTime at);
}
