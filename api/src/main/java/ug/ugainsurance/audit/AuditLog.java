package ug.ugainsurance.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import ug.ugainsurance.audit.domain.AuditEvent;
import ug.ugainsurance.audit.infrastructure.AuditEventRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The append-only audit log (SDD 5.2.4, FR-S-06, NFR-S-05). Every staff and system action on
 * client data writes one row: who, role, action, record, insurer, device and time.
 *
 * Each row stores the hash of the previous row of the same insurer, so changing or removing any
 * row later breaks the chain, and {@link #verify(UUID)} finds where. The database also refuses
 * UPDATE and DELETE on the table (V7 trigger).
 *
 * <pre>auditLog.record(actor, "claim.declined", "claims", claim.getId(), Map.of("clause", "4.2"));</pre>
 */
@Service
public class AuditLog {

    private final AuditEventRepository events;
    private final ug.ugainsurance.audit.infrastructure.RecordViewRepository views;
    private final JdbcTemplate jdbc;
    private final JsonMapper canonicalJson = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    public AuditLog(AuditEventRepository events, ug.ugainsurance.audit.infrastructure.RecordViewRepository views, JdbcTemplate jdbc) {
        this.events = events;
        this.views = views;
        this.jdbc = jdbc;
    }

    /** Writes in the caller's transaction, so the audit row commits or rolls back with the change. */
    @Transactional(propagation = Propagation.REQUIRED)
    public AuditEvent record(Actor actor, String action, String entity, UUID entityId, Map<String, Object> details) {
        return record(actor, action, entity, entityId, details, null);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public AuditEvent record(Actor actor, String action, String entity, UUID entityId,
            Map<String, Object> details, String device) {
        UUID insurerId = InsurerContext.require();

        // One writer per insurer at a time, so two rows never claim the same previous hash
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class,
                "audit:" + insurerId);
        String prevHash = jdbc.query(
                "select hash from audit_events where insurer_id = ? order by seq desc limit 1",
                rs -> rs.next() ? rs.getString(1) : null, insurerId);

        AuditEvent event = new AuditEvent();
        event.setInsurerId(insurerId);
        event.setActorType(actor.type());
        event.setActorId(actor.id());
        event.setRole(actor.role());
        event.setAction(action);
        event.setEntity(entity);
        event.setEntityId(entityId);
        event.setDevice(device);
        event.setDetails(details);
        // PostgreSQL keeps microseconds; hash the same value the database will return
        event.setAt(OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));
        event.setPrevHash(prevHash);
        event.setHash(hashOf(event));
        // Flush now so the next record() in this transaction sees this row as the previous one
        return events.saveAndFlush(event);
    }

    /**
     * Writes that a staff member opened a client's record, with the reason they gave (FR-S-12, SDD 3.7.5). The row
     * is {@code record_view}; an audit event is written too so the one chain shows it with everything else.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordView(Actor actor, UUID clientId, String reason, boolean fullIdShown) {
        ug.ugainsurance.audit.domain.RecordView v = new ug.ugainsurance.audit.domain.RecordView();
        v.setInsurerId(InsurerContext.require());
        v.setStaffId(actor.id());
        v.setClientId(clientId);
        v.setReason(reason);
        v.setFullIdShown(fullIdShown);
        views.save(v);
        record(actor, fullIdShown ? "client_full_id_viewed" : "client_record_opened", "clients", clientId, Map.of("reason", reason));
    }

    /** The last people to open this client's record, newest first. */
    public record View(UUID staffId, String reason, boolean fullIdShown, java.time.OffsetDateTime at) {
    }

    @Transactional(readOnly = true)
    public java.util.List<View> viewsOf(UUID clientId) {
        return views.findTop20ByInsurerIdAndClientIdOrderByViewedAtDesc(InsurerContext.require(), clientId).stream()
                .map(v -> new View(v.getStaffId(), v.getReason(), Boolean.TRUE.equals(v.getFullIdShown()), v.getViewedAt())).toList();
    }

    /** True when this person opened the record (with a reason) since the time given. */
    @Transactional(readOnly = true)
    public boolean openedSince(Actor actor, UUID clientId, java.time.OffsetDateTime since) {
        return views.existsByInsurerIdAndStaffIdAndClientIdAndViewedAtAfter(InsurerContext.require(), actor.id(), clientId, since);
    }

    /** One row of a search: what happened, to what, by whom, when. {@code seq} is the cursor for the next page. */
    public record Found(long seq, UUID id, String action, String actorType, UUID actorId, String role, String entity, UUID entityId,
                        Map<String, Object> details, OffsetDateTime at) {
    }

    /** Most rows one search returns; the screen pages with {@code beforeSeq}. */
    public static final int PAGE = 50;

    /**
     * Searches the current insurer's log, newest first (FR-S-06). Every filter is optional; {@code beforeSeq} is the
     * cursor, the smallest seq of the previous page. The text is matched against the action and entity names only,
     * never the details, so a search cannot be used to probe what a reason said.
     */
    @Transactional(readOnly = true)
    public List<Found> search(String action, String entity, UUID actorId, UUID entityId, OffsetDateTime from, OffsetDateTime to,
                              Long beforeSeq) {
        StringBuilder sql = new StringBuilder("select seq, id, action, actor_type, actor_id, role, entity, entity_id, details::text, at "
                + "from audit_events where insurer_id = ?");
        List<Object> args = new java.util.ArrayList<>();
        args.add(InsurerContext.require());
        if (action != null && !action.isBlank()) {
            sql.append(" and action ilike ?");
            args.add("%" + action.trim() + "%");
        }
        if (entity != null && !entity.isBlank()) {
            sql.append(" and entity = ?");
            args.add(entity.trim());
        }
        if (actorId != null) {
            sql.append(" and actor_id = ?");
            args.add(actorId);
        }
        if (entityId != null) {
            sql.append(" and entity_id = ?");
            args.add(entityId);
        }
        if (from != null) {
            sql.append(" and at >= ?");
            args.add(from);
        }
        if (to != null) {
            sql.append(" and at < ?");
            args.add(to);
        }
        if (beforeSeq != null) {
            sql.append(" and seq < ?");
            args.add(beforeSeq);
        }
        sql.append(" order by seq desc limit ").append(PAGE);
        return jdbc.query(sql.toString(), (rs, i) -> new Found(rs.getLong("seq"), rs.getObject("id", UUID.class), rs.getString("action"),
                rs.getString("actor_type"), rs.getObject("actor_id", UUID.class), rs.getString("role"), rs.getString("entity"),
                rs.getObject("entity_id", UUID.class), readDetails(rs.getString(9)), rs.getObject("at", OffsetDateTime.class)), args.toArray());
    }

    private Map<String, Object> readDetails(String text) {
        if (text == null) {
            return Map.of();
        }
        try {
            return canonicalJson.readValue(text, new tools.jackson.core.type.TypeReference<Map<String, Object>>() { });
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    /** A recorded event as other modules read it. */
    public record Entry(UUID id, String action, String actorType, UUID actorId, String entity, UUID entityId,
                        Map<String, Object> details, java.time.OffsetDateTime at) {
    }

    /** The current insurer's events of one kind since a time, newest first (at most 100). */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<Entry> find(String action, java.time.OffsetDateTime since) {
        return events.findTop100ByInsurerIdAndActionAndAtAfterOrderByAtDesc(InsurerContext.require(), action, since).stream()
                .map(e -> new Entry(e.getId(), e.getAction(), e.getActorType(), e.getActorId(), e.getEntity(), e.getEntityId(),
                        e.getDetails(), e.getAt())).toList();
    }

    /**
     * Recomputes the chain for one insurer. Returns the id of the first row that does not match,
     * or null when the whole chain is intact.
     */
    @Transactional(readOnly = true)
    public UUID verify(UUID insurerId) {
        String expectedPrev = null;
        List<AuditEvent> chain = events.findByInsurerIdOrderBySeqAsc(insurerId);
        for (AuditEvent event : chain) {
            if (!Objects.equals(event.getPrevHash(), expectedPrev) || !event.getHash().equals(hashOf(event))) {
                return event.getId();
            }
            expectedPrev = event.getHash();
        }
        return null;
    }

    private String hashOf(AuditEvent e) {
        String content = String.join("|",
                String.valueOf(e.getPrevHash()),
                String.valueOf(e.getInsurerId()),
                e.getActorType(),
                String.valueOf(e.getActorId()),
                String.valueOf(e.getRole()),
                e.getAction(),
                e.getEntity(),
                String.valueOf(e.getEntityId()),
                String.valueOf(e.getDevice()),
                e.getDetails() == null ? "null" : canonicalJson.writeValueAsString(e.getDetails()),
                e.getAt().toInstant().truncatedTo(ChronoUnit.MICROS).toString());
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha256.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
