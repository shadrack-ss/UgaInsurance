package ug.ugainsurance.claims;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Component;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.claims.ClaimViews.ChecklistLine;
import ug.ugainsurance.claims.ClaimViews.Decision;
import ug.ugainsurance.claims.ClaimViews.DocsRequest;
import ug.ugainsurance.claims.ClaimViews.Document;
import ug.ugainsurance.claims.ClaimViews.Msg;
import ug.ugainsurance.claims.ClaimViews.Stage;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.domain.ClaimDocument;
import ug.ugainsurance.claims.domain.Message;
import ug.ugainsurance.claims.infrastructure.ClaimDocumentRepository;
import ug.ugainsurance.claims.infrastructure.MessageRepository;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.content.PublishedContent.ClaimCheckItem;
import ug.ugainsurance.content.PublishedContent.ClaimType;
import ug.ugainsurance.files.Files;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.StaffDirectory;

/** Pieces of a claim shown to both the client and staff, and the one way a file is added to a claim. */
@Component
class ClaimParts {

    /**
     * The same cap as an application. A claim with 30 files is more than an officer reads, and the limit stops a
     * stuck retry loop from filling the disk.
     */
    static final int MAX_DOCUMENTS = 30;
    /**
     * What a file can be called. The database check in V16 lists the same words.
     */
    static final Set<String> CLIENT_KINDS = Set.of("damage_photo", "police_report", "medical_report", "invoice",
            "driving_permit", "death_certificate", "burial_permit", "id_copy", "document", "other");
    /**
     * The adjuster's report can only be added by staff, so a client cannot pass a document off as the
     * insurer's own.
     */
    static final Set<String> STAFF_KINDS = Set.of("adjuster_report", "document", "other");
    /**
     * Longitude and latitude in GPS terms (SRID 4326), the system the {@code geography} columns use.
     */
    private static final GeometryFactory GEO = new GeometryFactory(new PrecisionModel(), 4326);

    private final ClaimDocumentRepository documents;
    private final MessageRepository messages;
    private final Files files;
    private final StaffDirectory staff;
    private final ClientDirectory clients;
    private final PublishedContent content;

    ClaimParts(ClaimDocumentRepository documents, MessageRepository messages, Files files, StaffDirectory staff,
               ClientDirectory clients, PublishedContent content) {
        this.documents = documents;
        this.messages = messages;
        this.files = files;
        this.staff = staff;
        this.clients = clients;
        this.content = content;
    }

    Optional<ClaimType> type(Claim c, UUID productId) {
        return content.claimRules(productId).flatMap(r -> r.types().stream().filter(t -> t.code().equals(c.getType())).findFirst());
    }

    List<ClaimDocument> documentRows(UUID claimId) {
        return documents.findByClaimIdOrderByCreatedAtAsc(claimId);
    }

    /** The checklist for the claim's type, each line marked provided once a file answers it (FR-C-02). */
    List<ChecklistLine> checklist(ClaimType type, List<ClaimDocument> docs) {
        if (type == null) {
            return List.of();
        }
        List<ChecklistLine> out = new ArrayList<>();
        for (ClaimCheckItem i : type.checklist()) {
            boolean provided = docs.stream().anyMatch(d -> i.key().equals(d.getRequirementKey()));
            out.add(new ChecklistLine(i.key(), i.label(), i.kind(), i.required(), i.photo(), provided));
        }
        return out;
    }

    /** Documents with a 15-minute link each; health documents only when the viewer may see them. */
    List<Document> documents(List<ClaimDocument> docs, boolean includeHealth) {
        List<Document> out = new ArrayList<>();
        for (ClaimDocument d : docs) {
            if (Boolean.TRUE.equals(d.getIsHealth()) && !includeHealth) {
                continue;
            }
            Files.FileInfo f = files.find(d.getFileId()).orElse(null);
            if (f == null) {
                continue;
            }
            out.add(new Document(d.getId(), d.getKind(), d.getRequirementKey(), f.contentType(), f.sizeBytes(), d.getTakenAt(),
                    d.getGps() == null ? null : d.getGps().getY(), d.getGps() == null ? null : d.getGps().getX(),
                    Boolean.TRUE.equals(d.getIsHealth()), d.getUploadedByStaffId() == null ? "client" : "staff",
                    files.link(d.getFileId()).url(), d.getCreatedAt()));
        }
        return out;
    }

    /** The conversation, oldest first, from the point of view of the viewer (FR-C-06). */
    List<Msg> messages(Claim c, String viewerType) {
        List<Message> rows = messages.findByClaimIdOrderBySentAtAsc(c.getId());
        Map<UUID, StaffDirectory.Person> people = staff.findAll(rows.stream().map(Message::getSenderStaffId)
                .filter(java.util.Objects::nonNull).toList());
        String clientName = clients.find(c.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client");
        List<Msg> out = new ArrayList<>();
        for (Message m : rows) {
            boolean fromClient = "client".equals(m.getSenderType());
            String name = fromClient ? ("client".equals(viewerType) ? "You" : clientName)
                    : people.containsKey(m.getSenderStaffId()) ? people.get(m.getSenderStaffId()).name() : "Claims officer";
            out.add(new Msg(m.getId(), m.getSenderType(), name, m.getBody(), m.getSentAt(), viewerType.equals(m.getSenderType()),
                    m.getReadAt() != null));
        }
        return out;
    }

    /** Marks what the other side wrote as read, now that this person has opened the claim. */
    void markRead(Claim c, String viewerType) {
        OffsetDateTime now = OffsetDateTime.now();
        for (Message m : messages.findByClaimIdOrderBySentAtAsc(c.getId())) {
            if (!viewerType.equals(m.getSenderType()) && m.getReadAt() == null) {
                m.setReadAt(now);
                messages.save(m);
            }
        }
    }

    int unread(Claim c, String viewerType) {
        return (int) messages.findByClaimIdOrderBySentAtAsc(c.getId()).stream()
                .filter(m -> !viewerType.equals(m.getSenderType()) && m.getReadAt() == null).count();
    }

    void addMessage(Claim c, Actor from, String body) {
        String text = body == null ? "" : body.trim();
        if (text.isEmpty() || text.length() > 2000) {
            throw ApiException.badRequest("invalid_message", "Write a message of up to 2,000 characters", "body");
        }
        Message m = new Message();
        m.setInsurerId(c.getInsurerId());
        m.setClaim(c);
        m.setSenderType(from.type());
        m.setSenderClientId("client".equals(from.type()) ? from.id() : null);
        m.setSenderStaffId("staff".equals(from.type()) ? from.id() : null);
        m.setBody(text);
        messages.save(m);
    }

    /**
     * Adds a photo or document to a claim (FR-C-03). A damage photo must be taken in the app so it
     * carries the time and place; a medical report is health data and marks the claim as such (FR-S-18).
     */
    ClaimDocument addDocument(Claim c, UUID productId, Actor uploader, String kind, String requirementKey, byte[] bytes,
                              OffsetDateTime takenAt, Double lat, Double lng) {
        boolean byStaff = "staff".equals(uploader.type());
        if (documents.findByClaimIdOrderByCreatedAtAsc(c.getId()).size() >= MAX_DOCUMENTS) {
            throw ApiException.unprocessable("too_many_documents", "A claim can have at most " + MAX_DOCUMENTS + " files", "file");
        }
        ClaimCheckItem item = null;
        if (requirementKey != null && !requirementKey.isBlank()) {
            item = type(c, productId).flatMap(t -> t.checklist().stream().filter(i -> i.key().equals(requirementKey)).findFirst())
                    .orElseThrow(() -> ApiException.unprocessable("unknown_requirement", "This claim has no checklist line called " + requirementKey, "requirementKey"));
        }
        String k = kind == null || kind.isBlank() ? (item != null ? item.kind() : byStaff ? "adjuster_report" : "document") : kind.trim();
        if (!(byStaff ? STAFF_KINDS : CLIENT_KINDS).contains(k)) {
            throw ApiException.badRequest("invalid_kind", "Choose what this file is", "kind");
        }
        if ("damage_photo".equals(k) && (takenAt == null || lat == null || lng == null)) {
            throw ApiException.unprocessable("photo_needs_time_and_place",
                    "Take this photo in the app so it carries the time and place", "file");
        }
        if (lat != null && (lat < -90 || lat > 90 || lng == null || lng < -180 || lng > 180)) {
            throw ApiException.badRequest("invalid_location", "The photo's location is not valid", "lat");
        }
        if (takenAt != null && takenAt.isAfter(OffsetDateTime.now().plusMinutes(10))) {
            throw ApiException.badRequest("invalid_time", "The photo's time is in the future", "takenAt");
        }
        Files.FileInfo f = files.store(uploader, bytes);
        ClaimDocument d = new ClaimDocument();
        d.setInsurerId(c.getInsurerId());
        d.setClaim(c);
        d.setFileId(f.id());
        d.setKind(k);
        d.setRequirementKey(item == null ? null : item.key());
        d.setTakenAt(takenAt);
        d.setHash(f.sha256());
        d.setIsHealth("medical_report".equals(k));
        d.setUploadedByStaffId(byStaff ? uploader.id() : null);
        if (lat != null && lng != null) {
            d.setGps(GEO.createPoint(new Coordinate(lng, lat)));
        }
        return documents.save(d);
    }

    /** What the client may read about the decision; a decline waiting for a second officer is not shown (FR-C-11). */
    Decision decision(Claim c) {
        boolean decided = Set.of(ClaimStates.APPROVED, ClaimStates.PAID, ClaimStates.DECLINED, ClaimStates.CLOSED).contains(c.getStatus());
        if (!decided || c.getDecidedAt() == null) {
            return null;
        }
        boolean declined = c.getAmountApprovedUgx() == null;
        return new Decision(declined ? "declined" : c.getPaidAt() != null ? "paid" : "approved", c.getAmountApprovedUgx(),
                c.getExcessAppliedUgx(), c.getAssessedLossUgx(), declined ? c.getDecisionClause() : null,
                declined ? c.getDecisionReason() : null, declined ? ClaimViews.HOW_TO_COMPLAIN : null, c.getDecidedAt(), c.getPaidAt());
    }

    DocsRequest docsRequest(Claim c) {
        if (c.getDocsRequestedAt() == null) {
            return null;
        }
        return new DocsRequest(c.getDocsRequestNote(), c.getDocsRequestedAt(), c.getDocsDueAt(), c.getDocsReplyNote(), c.getDocsRepliedAt());
    }

    /** The stage the client sees (FR-C-04): reported, assessment, decision, payout. */
    static String clientStage(Claim c) {
        return switch (c.getStatus()) {
            case "reported" -> "Reported";
            case "documents_requested" -> "More documents needed";
            case "under_assessment", "decline_awaiting_approval" -> "Being assessed";
            case "approved" -> "Approved, payout coming";
            case "paid" -> "Paid";
            case "declined" -> "Declined";
            case "closed" -> c.getAmountApprovedUgx() == null ? "Declined" : "Paid";
            default -> c.getStatus();
        };
    }

    static List<Stage> stages(Claim c) {
        boolean declined = c.getAmountApprovedUgx() == null && c.getDecidedAt() != null;
        int at = switch (c.getStatus()) {
            case "reported" -> 1;
            case "documents_requested", "under_assessment", "decline_awaiting_approval" -> 2;
            case "approved" -> 4;
            case "paid" -> 5;
            case "declined" -> 3;
            case "closed" -> declined ? 3 : 5;
            default -> 1;
        };
        String[][] steps = {{"reported", "Reported"}, {"assessment", "Assessment"},
                {"decision", declined && at == 3 ? "Declined" : "Decision"}, {"payout", "Payout"}};
        List<Stage> out = new ArrayList<>();
        for (int i = 0; i < steps.length; i++) {
            int n = i + 1;
            String state = declined && at == 3 ? (n < 3 ? "done" : n == 3 ? "stopped" : "todo")
                    : n < at ? "done" : n == at ? "current" : "todo";
            if (at == 5) {
                state = "done";
            }
            out.add(new Stage(steps[i][0], steps[i][1], state));
        }
        return out;
    }

    /** Time with the insurer, without the time spent waiting for the client (FR-C-10, FR-S-03). */
    static long waiting(Claim c) {
        OffsetDateTime end = c.getDecidedAt() != null ? c.getDecidedAt() : OffsetDateTime.now();
        long seconds = Duration.between(c.getReportedAt(), end).getSeconds() - c.getClockPausedSeconds();
        if (ClaimStates.DOCUMENTS_REQUESTED.equals(c.getStatus()) && c.getDocsRequestedAt() != null) {
            seconds -= Duration.between(c.getDocsRequestedAt(), OffsetDateTime.now()).getSeconds();
        }
        return Math.max(0, seconds);
    }
}
