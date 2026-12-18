package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.content.domain.ContentFlag;

import java.util.List;
import java.util.UUID;

public interface ContentFlagRepository extends JpaRepository<ContentFlag, UUID> {

    List<ContentFlag> findByVersionIdOrderByCreatedAtAsc(UUID versionId);

    @Modifying
    @Query("delete from ContentFlag f where f.version.id = :versionId")
    void deleteByVersion(UUID versionId);
}
