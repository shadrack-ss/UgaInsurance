package ug.ugainsurance.clientrecords;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.accounts.ClientDirectory.Detail;
import ug.ugainsurance.accounts.ClientDirectory.Found;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.claims.ClaimsDesk;
import ug.ugainsurance.claims.ClaimsDesk.ClientLine;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * The client list and the client record for staff (FR-S-12, SDD 3.7.5).
 *
 * <p>The list shows a name and a masked phone and needs no reason, because it tells staff nothing they could
 * misuse. <b>Opening a record needs a reason</b>, which is written to {@code record_view} and the audit chain
 * before anything is returned, so there is no way to read a record without leaving a trace. The National ID is
 * shown masked; <b>the whole number needs a second, further reason</b>, and only soon after the record was
 * opened, so it cannot be fetched cold by a guessed ID. Claims with health details stay hidden from staff
 * without the health permission, here as everywhere (FR-S-18).
 */
@Service
@Transactional
public class ClientRecords {

    /**
     * Who may look people up. Everyone who deals with clients; the content editor writes cards and has no reason to
     * see a person.
     */
    static final String[] ROLES = {Roles.UNDERWRITER, Roles.CLAIMS_OFFICER, Roles.CLAIMS_MANAGER, Roles.COMPLIANCE_OFFICER,
            Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR};

    /** A search of fewer letters than this matches half the client list and is refused. */
    static final int MIN_SEARCH = 2;

    /** Long enough to say something real ("complaint 41", "claim query"), short enough to stay a reason and not an essay. */
    static final int MIN_REASON = 10;
    static final int MAX_REASON = 300;

    /** The full ID can be asked for this long after the record was opened by the same person. */
    static final int FULL_ID_WINDOW_MINUTES = 30;

    public record Policy(UUID id, String number, String productTitle, String status, long sumInsuredUgx) {
    }

    public record Look(String staffName, String reason, boolean fullIdShown, OffsetDateTime at) {
    }

    public record Record(UUID id, String name, String phone, String language, String maskedNationalId, boolean hasNationalId,
                         String status, OffsetDateTime registeredAt, List<Policy> policies, List<ClientLine> claims,
                         List<Look> recentViews) {
    }

    private final ClientDirectory clients;
    private final Policies policies;
    private final ClaimsDesk claims;
    private final StaffDirectory staff;
    private final AuditLog audit;

    ClientRecords(ClientDirectory clients, Policies policies, ClaimsDesk claims, StaffDirectory staff, AuditLog audit) {
        this.clients = clients;
        this.policies = policies;
        this.claims = claims;
        this.staff = staff;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<Found> search(Actor actor, String text) {
        Roles.require(actor, ROLES);
        if (text == null || text.trim().length() < MIN_SEARCH) {
            throw ApiException.badRequest("search_too_short", "Type at least " + MIN_SEARCH + " letters of the name or digits of the phone", "q");
        }
        return clients.search(text);
    }

    /** Opens the record. The reason is logged first; if that fails nothing is returned. */
    public Record open(Actor actor, UUID clientId, String reason) {
        Roles.require(actor, ROLES);
        String why = reason(reason);
        Detail d = clients.detail(clientId).orElseThrow(() -> ApiException.notFound("client_not_found", "No such client"));
        audit.recordView(actor, clientId, why, false);
        List<Policy> pols = policies.forClient(clientId).stream()
                .map(p -> new Policy(p.id(), p.number(), p.productTitle(), p.status(), p.sumInsuredUgx())).toList();
        List<AuditLog.View> views = audit.viewsOf(clientId);
        Map<UUID, StaffDirectory.Person> names = staff.findAll(views.stream().map(AuditLog.View::staffId).toList());
        List<Look> looks = views.stream().map(v -> new Look(names.containsKey(v.staffId()) ? names.get(v.staffId()).name() : "Staff",
                v.reason(), v.fullIdShown(), v.at())).toList();
        return new Record(d.id(), d.name(), d.phone(), d.language(), d.maskedNationalId(), d.hasNationalId(), d.status(),
                d.registeredAt(), pols, claims.forClient(actor, clientId), looks);
    }

    /** The whole National ID number, for a further reason, soon after the record was opened (FR-S-12). */
    public String fullNationalId(Actor actor, UUID clientId, String reason) {
        Roles.require(actor, ROLES);
        String why = reason(reason);
        if (!audit.openedSince(actor, clientId, OffsetDateTime.now().minusMinutes(FULL_ID_WINDOW_MINUTES))) {
            throw ApiException.conflict("open_record_first", "Open the client's record first, then ask for the full ID number");
        }
        String nin = clients.fullNationalId(clientId).orElseThrow(() -> ApiException.notFound("no_national_id", "No National ID number is kept for this client"));
        audit.recordView(actor, clientId, why, true);
        return nin;
    }

    private static String reason(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.length() < MIN_REASON || r.length() > MAX_REASON) {
            throw ApiException.badRequest("reason_required", "Say why you need this, in " + MIN_REASON + " to " + MAX_REASON + " characters", "reason");
        }
        return r;
    }

    /** The insurer the call is for; here so a missing context fails before any read. */
    static UUID insurer() {
        return InsurerContext.require();
    }
}
