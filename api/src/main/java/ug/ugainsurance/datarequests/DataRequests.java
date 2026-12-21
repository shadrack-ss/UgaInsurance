package ug.ugainsurance.datarequests;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.datarequests.domain.DataRequest;
import ug.ugainsurance.datarequests.infrastructure.DataRequestRepository;
import ug.ugainsurance.shared.crypto.FieldCipher;
import ug.ugainsurance.shared.privacy.ClientDataEraser;
import ug.ugainsurance.shared.privacy.ClientDataSource;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.HealthDataAccess;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * Copy, correction and deletion requests (FR-A-05, FR-S-13). A client asks from the app; the compliance
 * officer, who is the insurer's data protection officer, checks who is asking and then carries it out.
 *
 * <p><b>Copy.</b> Every module's {@link ClientDataSource} adds its part, health answers included, and the result
 * is encrypted and kept until the client downloads it through a signed link sent by SMS to the phone on
 * record. The compliance officer never sees the copy, because they do not have the health-data permission
 * (FR-S-18); the system compiles it and the phone number is the proof it reaches the right person.
 *
 * <p><b>Correction.</b> Names and language the compliance officer can correct. A correction to a health answer
 * is routed to an underwriter or claims officer who holds the health permission, and only that person can finish it.
 *
 * <p><b>Deletion.</b> Each module's {@link ClientDataEraser} removes what it may and says what it kept and why;
 * the client's letter is built from those lines, so the letter and what really happened cannot disagree.
 */
@Service
@Transactional
public class DataRequests {

    /**
     * Days from a request to its answer. A placeholder until the insurer states its own target; the due date is
     * stored on the request, so changing this never moves a date a client was told.
     */
    static final int DUE_DAYS = 30;

    /** A request within this many days of its date is shown as due soon. */
    static final int DUE_SOON_DAYS = 5;

    /**
     * How long the SMS link works. Long enough for someone with no data bundle to reach a connection, short
     * enough that a forwarded text stops working; the compliance officer can send a new one.
     */
    static final long LINK_HOURS = 24;

    static final Set<String> TYPES = Set.of("copy", "correction", "deletion");
    static final Set<String> OPEN = Set.of("received", "in_progress");
    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    static final String[] HANDLERS = {Roles.COMPLIANCE_OFFICER, Roles.ADMINISTRATOR};
    /** Who a health correction can be routed to, if they hold the permission. */
    static final String[] HEALTH_ROLES = {Roles.UNDERWRITER, Roles.CLAIMS_OFFICER, Roles.CLAIMS_MANAGER};

    public record ClientView(UUID id, String ref, String type, String status, String stage, LocalDate dueAt, String letter,
                             boolean copyReady, OffsetDateTime createdAt) {
    }

    public record Row(UUID id, String ref, String type, String clientName, String status, LocalDate dueAt, boolean dueSoon,
                      boolean overdue, boolean health, boolean identityChecked, String routedTo, OffsetDateTime createdAt) {
    }

    public record Detail(UUID id, String ref, String type, UUID clientId, String clientName, String status, LocalDate dueAt,
                         boolean dueSoon, boolean overdue, boolean health, String details, boolean detailsHidden,
                         boolean identityChecked, String routedTo, String letter, boolean copyReady, OffsetDateTime createdAt,
                         boolean canVerify, boolean canRoute, boolean canComplete, boolean canCorrectProfile) {
    }

    public record Copy(String fileName, byte[] bytes) {
    }

    private final DataRequestRepository requests;
    private final ClientDirectory clients;
    private final List<ClientDataSource> sources;
    private final List<ClientDataEraser> erasers;
    private final FieldCipher cipher;
    private final ObjectMapper json;
    private final Notices notices;
    private final AuditLog audit;
    private final StaffDirectory staff;
    private final HealthDataAccess health;
    private final byte[] linkSecret;
    private final String publicUrl;

    DataRequests(DataRequestRepository requests, ClientDirectory clients, List<ClientDataSource> sources, List<ClientDataEraser> erasers,
                 FieldCipher cipher, ObjectMapper json, Notices notices, AuditLog audit, StaffDirectory staff, HealthDataAccess health,
                 @Value("${ugainsurance.security.file-link-secret:}") String linkSecret,
                 @Value("${ugainsurance.public-url:http://localhost:8080}") String publicUrl) {
        this.requests = requests;
        this.clients = clients;
        this.sources = sources;
        this.erasers = erasers;
        this.cipher = cipher;
        this.json = json;
        this.notices = notices;
        this.audit = audit;
        this.staff = staff;
        this.health = health;
        this.linkSecret = linkSecret.getBytes(StandardCharsets.UTF_8);
        this.publicUrl = publicUrl;
    }

    // ---- the client's side ----

    public ClientView make(UUID clientId, String type, String details, boolean aboutHealth) {
        if (type == null || !TYPES.contains(type)) {
            throw ApiException.badRequest("invalid_type", "Choose copy, correction or deletion", "type");
        }
        String text = details == null ? "" : details.trim();
        if ("correction".equals(type) && (text.length() < 10 || text.length() > 1000)) {
            throw ApiException.badRequest("invalid_details", "Say what is wrong and what it should be, in 10 to 1,000 characters", "details");
        }
        if (text.length() > 1000) {
            throw ApiException.badRequest("invalid_details", "Keep it to 1,000 characters", "details");
        }
        if (requests.existsByClientIdAndTypeAndStatusIn(clientId, type, OPEN)) {
            throw ApiException.conflict("request_open", "You already have an open request of this kind. We will answer it by its due date.");
        }
        DataRequest r = new DataRequest();
        r.setInsurerId(InsurerContext.require());
        r.setClientId(clientId);
        r.setType(type);
        r.setDetails(text.isEmpty() ? null : text);
        r.setHealth("correction".equals(type) && aboutHealth);
        r.setDueAt(LocalDate.now(KAMPALA).plusDays(DUE_DAYS));
        r = requests.save(r);
        audit.record(Actor.client(clientId), "data_request_made", "data_request", r.getId(), Map.of("type", type));
        DataRequest saved = r;
        clients.find(clientId).ifPresent(p -> notices.tell(p.id(), p.phone(), "data_request_received",
                "UgaInsurance: we have your request. We will answer by " + saved.getDueAt() + ".",
                "We have your request. We will answer by " + saved.getDueAt() + "."));
        return clientView(r);
    }

    @Transactional(readOnly = true)
    public List<ClientView> mine(UUID clientId) {
        return requests.findByClientIdAndInsurerIdOrderByCreatedAtDesc(clientId, InsurerContext.require()).stream().map(this::clientView).toList();
    }

    // ---- the staff side ----

    /**
     * The queue. The compliance officer and administrator see every request; someone with the health permission
     * sees only the health corrections routed to them.
     */
    @Transactional(readOnly = true)
    public List<Row> queue(Actor actor, String view) {
        UUID insurer = InsurerContext.require();
        List<DataRequest> list;
        if (Roles.has(actor, HANDLERS)) {
            list = switch (view == null ? "open" : view) {
                case "open" -> requests.findByInsurerIdAndStatusInOrderByDueAtAsc(insurer, OPEN);
                case "done" -> requests.findByInsurerIdAndStatusInOrderByDueAtAsc(insurer, Set.of("completed", "rejected"));
                case "all" -> requests.findByInsurerIdOrderByCreatedAtDesc(insurer);
                default -> throw ApiException.badRequest("unknown_view", "Choose open, done or all", "view");
            };
        } else if (Roles.has(actor, HEALTH_ROLES) && health.canSee(actor)) {
            list = requests.findByInsurerIdAndRoutedToIdAndStatusInOrderByDueAtAsc(insurer, actor.id(), OPEN);
        } else {
            throw ApiException.forbidden("role_not_allowed", "Your role cannot do this");
        }
        return list.stream().map(r -> new Row(r.getId(), ref(r), r.getType(), clientName(r), r.getStatus(), r.getDueAt(), dueSoon(r),
                overdue(r), r.isHealth(), r.getIdentityCheckedAt() != null, routedName(r), r.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(Actor actor, UUID id) {
        DataRequest r = find(id);
        mayView(actor, r);
        return detail(actor, r);
    }

    /** The compliance officer has checked who is asking (a call back, an ID on file): nothing is done before this. */
    public Detail verifyIdentity(Actor actor, UUID id) {
        Roles.require(actor, HANDLERS);
        DataRequest r = find(id);
        open(r);
        r.setIdentityCheckedAt(OffsetDateTime.now());
        r.setStatus("in_progress");
        r.setHandledById(actor.id());
        save(r);
        audit.record(actor, "data_request_identity_checked", "data_request", r.getId(), Map.of());
        return detail(actor, r);
    }

    /** Names and language, corrected after the identity check. Health answers are never changed here. */
    public Detail correctProfile(Actor actor, UUID id, String firstName, String middleName, String surname, String language) {
        Roles.require(actor, HANDLERS);
        DataRequest r = find(id);
        open(r);
        if (!"correction".equals(r.getType()) || r.isHealth()) {
            throw ApiException.conflict("not_a_profile_correction", "This request is not a correction of names or language");
        }
        checked(r);
        clients.correct(r.getClientId(), firstName, middleName, surname, language);
        audit.record(actor, "data_request_profile_corrected", "data_request", r.getId(), Map.of());
        return detail(actor, r);
    }

    /** Sends a health correction to someone who may see health answers. The compliance officer cannot do it themselves. */
    public Detail route(Actor actor, UUID id, UUID staffId) {
        Roles.require(actor, HANDLERS);
        DataRequest r = find(id);
        open(r);
        if (!r.isHealth()) {
            throw ApiException.conflict("not_health", "Only a correction to health information is routed");
        }
        checked(r);
        StaffDirectory.Person to = staff.find(staffId).orElseThrow(() -> ApiException.notFound("staff_not_found", "No such person"));
        if (!Set.of(HEALTH_ROLES).contains(to.role()) || !health.holds(staffId, to.role())) {
            throw ApiException.badRequest("no_health_permission", "Choose an underwriter or claims officer who holds the health-data permission", "staffId");
        }
        r.setRoutedToId(staffId);
        r.setStatus("in_progress");
        save(r);
        audit.record(actor, "data_request_routed", "data_request", r.getId(), Map.of("to", staffId.toString()));
        return detail(actor, r);
    }

    /** The people a health correction can be sent to, for the choice on the screen. */
    @Transactional(readOnly = true)
    public List<StaffDirectory.Person> healthOfficers(Actor actor) {
        Roles.require(actor, HANDLERS);
        List<StaffDirectory.Person> out = new ArrayList<>();
        for (String role : HEALTH_ROLES) {
            for (StaffDirectory.Person p : staff.active(InsurerContext.require(), role)) {
                if (health.holds(p.id(), role)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    /** Carries the request out and writes the letter. For a health correction only the person it was routed to may finish it. */
    public Detail complete(Actor actor, UUID id, String note) {
        DataRequest r = find(id);
        open(r);
        boolean routed = r.getRoutedToId() != null && r.getRoutedToId().equals(actor.id());
        if (r.isHealth()) {
            if (!routed || !health.canSee(actor)) {
                throw ApiException.forbidden("not_routed_to_you", r.getRoutedToId() == null
                        ? "Route this health correction to an officer with the health-data permission first"
                        : "Only the officer this was routed to can finish it");
            }
        } else {
            Roles.require(actor, HANDLERS);
        }
        checked(r);
        // Taken now: a deletion may close the account and replace the number
        String phone = clients.find(r.getClientId()).map(ClientDirectory.Person::phone).orElse(null);
        String extra = note == null || note.isBlank() ? "" : " " + note.trim();
        if (extra.length() > 1000) {
            throw ApiException.badRequest("invalid_note", "Keep the note to 1,000 characters", "note");
        }
        String letter;
        String sms = "UgaInsurance: we have answered your request. Open the app to read our letter.";
        switch (r.getType()) {
            case "copy" -> {
                String url = compileCopy(r);
                letter = "You asked for a copy of your data. It is ready. We sent a link to your phone by SMS; it works for " + LINK_HOURS
                        + " hours and shows everything we hold about you, including any health answers." + extra;
                sms = "UgaInsurance: your data copy is ready. Open it here: " + url + " (works for " + LINK_HOURS + " hours)";
            }
            case "correction" -> letter = "You asked us to correct your information: \"" + r.getDetails() + "\". We have looked at it and dealt with it." + extra;
            default -> {
                letter = deletionLetter(r) + extra;
                sms = "UgaInsurance: we have answered your request. Open the app to read our letter.";
            }
        }
        r.setLetterBody(letter);
        r.setLetterSentAt(OffsetDateTime.now());
        r.setStatus("completed");
        r.setHandledById(r.getHandledById() == null ? actor.id() : r.getHandledById());
        save(r);
        audit.record(actor, "data_request_completed", "data_request", r.getId(), Map.of("type", r.getType()));
        String smsText = sms;
        String inApp = "copy".equals(r.getType()) ? "Your data copy is ready. Check your SMS for the link."
                : "We have answered your request. Open it to read our letter.";
        if (phone != null) {
            // A closed account can no longer open the app, so the answer goes by SMS to the number the request came from
            String text = "deletion".equals(r.getType()) && letter.length() <= 300 ? "UgaInsurance: " + letter : smsText;
            notices.tell(r.getClientId(), phone, "data_request_done", text, inApp);
        }
        return detail(actor, r);
    }

    /** Refuses a request with the reason the client will read (an identity that could not be checked, say). */
    public Detail reject(Actor actor, UUID id, String reason) {
        Roles.require(actor, HANDLERS);
        DataRequest r = find(id);
        open(r);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 20 || why.length() > 1000) {
            throw ApiException.badRequest("invalid_reason", "Say why in plain words, in 20 to 1,000 characters", "reason");
        }
        r.setLetterBody("We could not carry out your request. " + why);
        r.setLetterSentAt(OffsetDateTime.now());
        r.setStatus("rejected");
        r.setHandledById(actor.id());
        save(r);
        audit.record(actor, "data_request_rejected", "data_request", r.getId(), Map.of());
        clients.find(r.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), "data_request_done",
                "UgaInsurance: we have answered your request. Open the app to read our letter.", "We have answered your request. Open it to read our letter."));
        return detail(actor, r);
    }

    /** Sends a fresh link for a copy already compiled, when the first one expired or never arrived. */
    public Detail resendLink(Actor actor, UUID id) {
        Roles.require(actor, HANDLERS);
        DataRequest r = find(id);
        if (!"copy".equals(r.getType()) || r.getCopyEnc() == null) {
            throw ApiException.conflict("no_copy", "There is no compiled copy to send");
        }
        String url = link(r.getId());
        clients.find(r.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), "data_copy_link",
                "UgaInsurance: your data copy link: " + url + " (works for " + LINK_HOURS + " hours)", "A new link for your data copy was sent by SMS."));
        audit.record(actor, "data_copy_link_resent", "data_request", r.getId(), Map.of());
        return detail(actor, r);
    }

    /** The overdue and due-soon counts for the waiting board. */
    @Transactional(readOnly = true)
    public int overdueCount() {
        return (int) requests.findByInsurerIdAndStatusInOrderByDueAtAsc(InsurerContext.require(), OPEN).stream().filter(DataRequests::overdue).count();
    }

    // ---- the signed link ----

    /**
     * The compiled copy behind a link. The link is the proof of identity (it went by SMS to the phone on record),
     * so it carries its own signature and expiry and needs no sign-in.
     */
    public Copy download(UUID id, long expires, String sig) {
        DataRequest r = requests.findById(id).orElseThrow(DataRequests::badLink);
        if (sig == null || !MessageDigest.isEqual(sig.getBytes(StandardCharsets.UTF_8), sign(id, expires).getBytes(StandardCharsets.UTF_8))
                || r.getCopyEnc() == null) {
            throw badLink();
        }
        if (Instant.now().getEpochSecond() > expires) {
            throw new ApiException(org.springframework.http.HttpStatus.GONE, "link_expired", "This link has expired. Ask your insurer to send a new one");
        }
        return InsurerContext.callAs(r.getInsurerId(), () -> {
            r.setDownloadedAt(OffsetDateTime.now());
            requests.save(r);
            audit.record(Actor.client(r.getClientId()), "data_copy_downloaded", "data_request", r.getId(), Map.of());
            return new Copy("my-data.json", cipher.decrypt(r.getCopyEnc()).getBytes(StandardCharsets.UTF_8));
        });
    }

    // ---- internals ----

    private String compileCopy(DataRequest r) {
        Map<String, Object> copy = new LinkedHashMap<>();
        copy.put("preparedAt", OffsetDateTime.now().toString());
        copy.put("note", "This is everything the insurer holds about you, including health answers. Keep it safe.");
        for (ClientDataSource s : sources) {
            copy.put(s.section(), s.collect(r.getClientId()));
        }
        r.setCopyEnc(cipher.encrypt(FieldCipher.Key.HEALTH, json.writeValueAsString(copy)));
        r.setCopyReadyAt(OffsetDateTime.now());
        return link(r.getId());
    }

    private String deletionLetter(DataRequest r) {
        UUID clientId = r.getClientId();
        boolean keep = erasers.stream().anyMatch(e -> e.mustKeepRecords(clientId));
        List<String> deleted = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        for (ClientDataEraser e : erasers) {
            ClientDataEraser.Outcome o = e.erase(clientId, !keep);
            deleted.addAll(o.deleted());
            kept.addAll(o.kept());
        }
        StringBuilder b = new StringBuilder("You asked us to delete your data. ");
        b.append(deleted.isEmpty() ? "Nothing needed deleting beyond what is below. " : "We deleted: " + String.join(" ", deleted) + " ");
        b.append(kept.isEmpty() ? "We kept nothing." : "We kept, and why: " + String.join(" ", kept));
        return b.toString();
    }

    private String link(UUID id) {
        long expires = Instant.now().plusSeconds(LINK_HOURS * 3600).getEpochSecond();
        return publicUrl + "/v1/data-copies/" + id + "?expires=" + expires + "&sig=" + sign(id, expires);
    }

    private String sign(UUID id, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(linkSecret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(("data-copy:" + id + ":" + expires).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException badLink() {
        return ApiException.notFound("link_invalid", "This link is not valid");
    }

    private void open(DataRequest r) {
        if (!OPEN.contains(r.getStatus())) {
            throw ApiException.conflict("invalid_state", "This request is already " + r.getStatus());
        }
    }

    private static void checked(DataRequest r) {
        if (r.getIdentityCheckedAt() == null) {
            throw ApiException.conflict("identity_not_checked", "Check who is asking before doing anything");
        }
    }

    private void mayView(Actor actor, DataRequest r) {
        if (Roles.has(actor, HANDLERS)) {
            return;
        }
        if (r.getRoutedToId() != null && r.getRoutedToId().equals(actor.id()) && health.canSee(actor)) {
            return;
        }
        throw ApiException.forbidden("role_not_allowed", "Your role cannot do this");
    }

    private void save(DataRequest r) {
        r.setUpdatedAt(OffsetDateTime.now());
        requests.save(r);
    }

    private ClientView clientView(DataRequest r) {
        boolean done = Set.of("completed", "rejected").contains(r.getStatus());
        return new ClientView(r.getId(), ref(r), r.getType(), r.getStatus(), stage(r.getStatus()), r.getDueAt(),
                done ? r.getLetterBody() : null, r.getCopyEnc() != null, r.getCreatedAt());
    }

    private Detail detail(Actor actor, DataRequest r) {
        boolean handler = Roles.has(actor, HANDLERS);
        boolean routedToMe = r.getRoutedToId() != null && r.getRoutedToId().equals(actor.id());
        boolean hideDetails = r.isHealth() && !health.canSee(actor);
        boolean isOpen = OPEN.contains(r.getStatus());
        boolean checked = r.getIdentityCheckedAt() != null;
        return new Detail(r.getId(), ref(r), r.getType(), r.getClientId(), clientName(r), r.getStatus(), r.getDueAt(), dueSoon(r),
                overdue(r), r.isHealth(), hideDetails ? null : r.getDetails(), hideDetails, checked, routedName(r), r.getLetterBody(),
                r.getCopyEnc() != null, r.getCreatedAt(), handler && isOpen && !checked,
                handler && isOpen && checked && r.isHealth(),
                isOpen && checked && (r.isHealth() ? routedToMe : handler),
                handler && isOpen && checked && "correction".equals(r.getType()) && !r.isHealth());
    }

    static String stage(String status) {
        return switch (status) {
            case "received" -> "We have your request";
            case "in_progress" -> "We are working on it";
            case "completed" -> "Done";
            default -> "We could not do it";
        };
    }

    static String ref(DataRequest r) {
        return "DR-" + r.getId().toString().substring(0, 6).toUpperCase();
    }

    static boolean overdue(DataRequest r) {
        return OPEN.contains(r.getStatus()) && LocalDate.now(KAMPALA).isAfter(r.getDueAt());
    }

    static boolean dueSoon(DataRequest r) {
        return OPEN.contains(r.getStatus()) && !overdue(r) && !LocalDate.now(KAMPALA).plusDays(DUE_SOON_DAYS).isBefore(r.getDueAt());
    }

    private String clientName(DataRequest r) {
        return clients.find(r.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client");
    }

    private String routedName(DataRequest r) {
        return r.getRoutedToId() == null ? null : staff.find(r.getRoutedToId()).map(StaffDirectory.Person::name).orElse(null);
    }

    private DataRequest find(UUID id) {
        return requests.findByIdAndInsurerId(id, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("data_request_not_found", "No such request"));
    }
}
