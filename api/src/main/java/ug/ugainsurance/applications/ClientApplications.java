package ug.ugainsurance.applications;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.ApplicationViews.BeneficiaryInput;
import ug.ugainsurance.applications.ApplicationViews.ClientApplication;
import ug.ugainsurance.applications.ApplicationViews.ClientRow;
import ug.ugainsurance.applications.ApplicationViews.Document;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ApplicationDocument;
import ug.ugainsurance.applications.domain.Beneficiary;
import ug.ugainsurance.applications.domain.ProposalField;
import ug.ugainsurance.applications.infrastructure.ApplicationDocumentRepository;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.BeneficiaryRepository;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.files.Files;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.HealthDataAccess;
import ug.ugainsurance.staff.StaffDirectory;
import ug.ugainsurance.shared.security.Roles;

/**
 * A client applying for cover (UC-02): start, fill and save a draft (FR-P-01, FR-P-08), upload ID,
 * photos and documents (FR-P-02), name beneficiaries (FR-P-14), submit with the declaration
 * (FR-P-03), answer a request for information (FR-P-12), follow the stage (FR-P-11).
 */
@Service
@Transactional
public class ClientApplications {

    static final Set<String> EDITABLE = Set.of(ApplicationStates.DRAFT, ApplicationStates.INFO_REQUESTED);
    static final Set<String> RELATIONSHIPS = Set.of("spouse", "child", "parent", "sibling", "other relative", "friend", "other");
    static final Set<String> KINDS = Set.of("national_id", "photo", "logbook", "document", "info_reply", "other");
    static final int MAX_BENEFICIARIES = 10;
    static final int MAX_DOCUMENTS = 30;
    private static final Pattern PHONE = Pattern.compile("^(\\+256|0)7[0-9]{8}$");
    private static final GeometryFactory GEO = new GeometryFactory(new PrecisionModel(), 4326);

    private final ApplicationRepository applications;
    private final ApplicationDocumentRepository documents;
    private final BeneficiaryRepository beneficiaries;
    private final ProposalForms forms;
    private final ApplicationStates states;
    private final ApplicationParts parts;
    private final PublishedContent content;
    private final ClientDirectory clients;
    private final Files files;
    private final StaffDirectory staff;
    private final HealthDataAccess health;

    ClientApplications(ApplicationRepository applications, ApplicationDocumentRepository documents,
                       BeneficiaryRepository beneficiaries, ProposalForms forms, ApplicationStates states,
                       ApplicationParts parts, PublishedContent content, ClientDirectory clients, Files files,
                       StaffDirectory staff, HealthDataAccess health) {
        this.applications = applications;
        this.documents = documents;
        this.beneficiaries = beneficiaries;
        this.forms = forms;
        this.states = states;
        this.parts = parts;
        this.content = content;
        this.clients = clients;
        this.files = files;
        this.staff = staff;
        this.health = health;
    }

    /** Opens a draft, or returns the client's open application for this product (one at a time). */
    public ClientApplication start(UUID clientId, UUID productId, UUID versionId) {
        PublishedContent.ProductTerms p = content.terms(productId).filter(PublishedContent.ProductTerms::active)
                .orElseThrow(() -> ApiException.notFound("product_not_found", "No such product"));
        List<Application> open = applications.findOpen(clientId, productId, ApplicationStates.OPEN);
        if (!open.isEmpty()) {
            return view(open.get(0));
        }
        UUID version = p.publishedVersionId();
        if (versionId != null) {
            // The version the client read, even if a newer one was published since (SDD 3.2.1 v)
            version = content.readableVersion(versionId).filter(v -> v.productId().equals(productId))
                    .map(PublishedContent.VersionContent::versionId)
                    .orElseThrow(() -> ApiException.unprocessable("unknown_version", "That content is not part of this product", "versionId"));
        }
        if (version == null) {
            throw ApiException.unprocessable("not_published", "This product cannot be applied for yet", "productId");
        }
        Application a = new Application();
        a.setInsurerId(InsurerContext.require());
        a.setClientId(clientId);
        a.setProductId(productId);
        a.setContentVersionId(version);
        a = applications.saveAndFlush(a);
        states.record(a, null, ApplicationStates.DRAFT, Actor.client(clientId), "application_started");
        return view(a);
    }

    @Transactional(readOnly = true)
    public List<ClientRow> mine(UUID clientId) {
        return applications.findByClientIdOrderByCreatedAtDesc(clientId).stream().map(a -> new ClientRow(a.getId(),
                a.getNumber(), a.getProductId(), title(a), a.getStatus(), ApplicationParts.clientStage(a.getStatus()),
                a.getUpdatedAt() == null ? a.getCreatedAt() : a.getUpdatedAt(), a.getRenewsPolicyId())).toList();
    }

    @Transactional(readOnly = true)
    public ClientApplication get(UUID clientId, UUID id) {
        return view(own(clientId, id));
    }

    /** Saves answers to a draft, or while information is requested (FR-P-08, FR-P-12). */
    public ClientApplication saveAnswers(UUID clientId, UUID id, Map<String, Object> answers) {
        Application a = editable(clientId, id);
        if (answers == null || answers.size() > 200) {
            throw ApiException.badRequest("invalid_answers", "Send the answers as fields and values", "answers");
        }
        ProposalForms.Checked checked = forms.check(forms.fields(a.getProductId()), answers);
        Map<String, Object> merged = new LinkedHashMap<>(a.getAnswers());
        merged.putAll(checked.answers());
        merged.values().removeIf(java.util.Objects::isNull);
        if (checked.nationalId() != null) {
            String masked = clients.setNationalId(clientId, checked.nationalId());
            forms.fields(a.getProductId()).stream().filter(f -> "national_id".equals(f.getFieldType()))
                    .forEach(f -> merged.put(f.getFieldKey(), masked));
        }
        a.setAnswers(merged);
        if (!checked.health().isEmpty()) {
            forms.storeHealthAnswers(a, checked.health());
        }
        a.setUpdatedAt(OffsetDateTime.now());
        return view(applications.save(a));
    }

    /** Names who receives the payout; the shares total 100 (FR-P-14). Frozen at signing by the database. */
    public ClientApplication setBeneficiaries(UUID clientId, UUID id, List<BeneficiaryInput> people) {
        Application a = editable(clientId, id);
        String mode = content.terms(a.getProductId()).map(PublishedContent.ProductTerms::beneficiaries).orElse("none");
        if ("none".equals(mode)) {
            throw ApiException.unprocessable("beneficiaries_not_offered", "This cover does not pay named people", "beneficiaries");
        }
        List<BeneficiaryInput> list = people == null ? List.of() : people;
        if (list.size() > MAX_BENEFICIARIES) {
            throw ApiException.badRequest("too_many_beneficiaries", "Name at most " + MAX_BENEFICIARIES + " people", "beneficiaries");
        }
        int total = 0;
        for (int i = 0; i < list.size(); i++) {
            BeneficiaryInput b = list.get(i);
            String at = "beneficiaries[" + i + "]";
            name(b.firstName(), at + ".firstName", true);
            name(b.middleName(), at + ".middleName", false);
            name(b.surname(), at + ".surname", true);
            if (b.relationship() == null || !RELATIONSHIPS.contains(b.relationship().trim().toLowerCase())) {
                throw ApiException.badRequest("invalid_relationship", "Choose how this person is related to you", at + ".relationship");
            }
            if (b.phone() != null && !b.phone().isBlank() && !PHONE.matcher(b.phone().replaceAll("\\s", "")).matches()) {
                throw ApiException.badRequest("invalid_phone", "Enter a Ugandan mobile number such as 0772 123 456", at + ".phone");
            }
            if (b.sharePercent() == null || b.sharePercent() < 1 || b.sharePercent() > 100) {
                throw ApiException.badRequest("invalid_share", "Each share is between 1 and 100%", at + ".sharePercent");
            }
            total += b.sharePercent();
        }
        if (!list.isEmpty() && total != 100) {
            throw ApiException.unprocessable("shares_total", "The shares add up to " + total + "%. They must total 100%.", "beneficiaries");
        }
        beneficiaries.deleteByApplication(a.getId());
        beneficiaries.flush();
        for (BeneficiaryInput b : list) {
            Beneficiary row = new Beneficiary();
            row.setInsurerId(a.getInsurerId());
            row.setApplication(a);
            row.setFirstName(b.firstName().trim());
            row.setMiddleName(b.middleName() == null || b.middleName().isBlank() ? null : b.middleName().trim());
            row.setSurname(b.surname().trim());
            row.setRelationship(b.relationship().trim().toLowerCase());
            row.setPhone(b.phone() == null || b.phone().isBlank() ? null : e164(b.phone()));
            row.setSharePercent(b.sharePercent());
            beneficiaries.save(row);
        }
        a.setUpdatedAt(OffsetDateTime.now());
        return view(applications.save(a));
    }

    /**
     * Adds a photo or document (FR-P-02). A photo of the insured vehicle or property must carry
     * the time it was taken and where. Medical documents are health data (FR-S-18).
     */
    public Document upload(UUID clientId, UUID id, String fieldKey, String kind, byte[] bytes,
                           OffsetDateTime takenAt, Double lat, Double lng, boolean medical) {
        Application a = editable(clientId, id);
        if (documents.findByApplicationIdOrderByCreatedAtAsc(a.getId()).size() >= MAX_DOCUMENTS) {
            throw ApiException.unprocessable("too_many_documents", "An application can have at most " + MAX_DOCUMENTS + " files", "file");
        }
        ProposalField field = null;
        if (fieldKey != null && !fieldKey.isBlank()) {
            field = forms.fields(a.getProductId()).stream().filter(f -> f.getFieldKey().equals(fieldKey)).findFirst()
                    .filter(f -> "photo".equals(f.getFieldType()) || "document".equals(f.getFieldType()))
                    .orElseThrow(() -> ApiException.unprocessable("unknown_field", "This form has no upload called " + fieldKey, "fieldKey"));
        }
        String k = kind == null || kind.isBlank()
                ? (ApplicationStates.INFO_REQUESTED.equals(a.getStatus()) && field == null ? "info_reply"
                : field != null && "photo".equals(field.getFieldType()) ? "photo" : "document")
                : kind.trim();
        if (!KINDS.contains(k)) {
            throw ApiException.badRequest("invalid_kind", "Choose what this file is", "kind");
        }
        boolean photoOfInsured = field != null && "photo".equals(field.getFieldType());
        if (photoOfInsured && (takenAt == null || lat == null || lng == null)) {
            throw ApiException.unprocessable("photo_needs_time_and_place",
                    "Take this photo in the app so it carries the time and place", "file");
        }
        if (lat != null && (lat < -90 || lat > 90 || lng == null || lng < -180 || lng > 180)) {
            throw ApiException.badRequest("invalid_location", "The photo's location is not valid", "lat");
        }
        if (takenAt != null && takenAt.isAfter(OffsetDateTime.now().plusMinutes(10))) {
            throw ApiException.badRequest("invalid_time", "The photo's time is in the future", "takenAt");
        }
        Files.FileInfo f = files.store(Actor.client(clientId), bytes);
        ApplicationDocument d = new ApplicationDocument();
        d.setInsurerId(a.getInsurerId());
        d.setApplication(a);
        d.setFileId(f.id());
        d.setFieldKey(field == null ? null : field.getFieldKey());
        d.setKind(k);
        d.setTakenAt(takenAt);
        if (lat != null) {
            d.setGps(GEO.createPoint(new Coordinate(lng, lat)));
        }
        d.setIsHealth(medical || (field != null && Boolean.TRUE.equals(field.getIsHealth())));
        documents.save(d);
        a.setUpdatedAt(OffsetDateTime.now());
        applications.save(a);
        return parts.documents(a.getId(), true).stream().filter(x -> x.id().equals(d.getId())).findFirst().orElseThrow();
    }

    /** Takes a file off a draft, e.g. to retake a photo. Files sent to the insurer stay. */
    public ClientApplication removeDocument(UUID clientId, UUID id, UUID documentId) {
        Application a = own(clientId, id);
        if (!ApplicationStates.DRAFT.equals(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "Files can be removed only before you submit");
        }
        ApplicationDocument d = documents.findByIdAndApplicationId(documentId, a.getId())
                .orElseThrow(() -> ApiException.notFound("document_not_found", "No such file on this application"));
        documents.delete(d);
        return view(a);
    }

    /** Sends the application to an underwriter, with the client's declaration (FR-P-03). */
    public ClientApplication submit(UUID clientId, UUID id, Boolean declaration) {
        Application a = own(clientId, id);
        if (!ApplicationStates.DRAFT.equals(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "This application was already sent");
        }
        if (!Boolean.TRUE.equals(declaration)) {
            throw ApiException.unprocessable("declaration_required",
                    "Confirm that your answers are true; a false answer can cancel your cover", "declaration");
        }
        List<String> missing = missing(a);
        if (!missing.isEmpty()) {
            throw ApiException.unprocessable("incomplete", "Some answers are still needed: " + String.join(", ", missing), missing.get(0));
        }
        OffsetDateTime now = OffsetDateTime.now();
        a.setDeclaredAt(now);
        a.setSubmittedAt(now);
        a.setHasHealth(hasHealth(a));
        a.setAssignedToId(pickUnderwriter(a.getHasHealth()));
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.SUBMITTED, Actor.client(clientId), "application_submitted", null);
        return view(applications.save(a));
    }

    /** Answers a request for information; the waiting clock starts again (FR-P-12). */
    public ClientApplication reply(UUID clientId, UUID id, String note) {
        Application a = own(clientId, id);
        if (!ApplicationStates.INFO_REQUESTED.equals(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "The insurer is not waiting for anything from you");
        }
        String n = note == null ? "" : note.trim();
        boolean uploaded = documents.findByApplicationIdOrderByCreatedAtAsc(a.getId()).stream()
                .anyMatch(d -> d.getCreatedAt() != null && d.getCreatedAt().isAfter(a.getInfoRequestedAt()));
        if (n.isEmpty() && !uploaded) {
            throw ApiException.unprocessable("reply_required", "Add what was asked for, or write a reply", "note");
        }
        if (n.length() > 1000) {
            throw ApiException.badRequest("too_long", "A reply can have at most 1,000 characters", "note");
        }
        OffsetDateTime now = OffsetDateTime.now();
        a.setInfoReplyNote(n.isEmpty() ? null : n);
        a.setInfoRepliedAt(now);
        a.setClockPausedSeconds(a.getClockPausedSeconds() + Duration.between(a.getInfoRequestedAt(), now).getSeconds());
        a.setHasHealth(hasHealth(a));
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.SUBMITTED, Actor.client(clientId), "application_info_sent", null);
        return view(applications.save(a));
    }

    public ClientApplication withdraw(UUID clientId, UUID id) {
        Application a = own(clientId, id);
        a.setWithdrawnAt(OffsetDateTime.now());
        a.setUpdatedAt(OffsetDateTime.now());
        states.move(a, ApplicationStates.WITHDRAWN, Actor.client(clientId), "application_withdrawn", null);
        return view(applications.save(a));
    }

    // ---- helpers ----

    /** Required answers and uploads still missing, by label. */
    List<String> missing(Application a) {
        List<ProposalField> form = forms.fields(a.getProductId());
        Map<String, Object> healthAnswers = forms.healthAnswers(a);
        Set<String> uploaded = new HashSet<>();
        documents.findByApplicationIdOrderByCreatedAtAsc(a.getId()).forEach(d -> {
            if (d.getFieldKey() != null) {
                uploaded.add(d.getFieldKey());
            }
        });
        List<String> out = new ArrayList<>();
        for (ProposalField f : form) {
            if (!Boolean.TRUE.equals(f.getRequired())) {
                continue;
            }
            boolean answered = switch (f.getFieldType()) {
                case "photo", "document" -> uploaded.contains(f.getFieldKey());
                default -> Boolean.TRUE.equals(f.getIsHealth()) ? healthAnswers.get(f.getFieldKey()) != null
                        : a.getAnswers().get(f.getFieldKey()) != null;
            };
            if (!answered) {
                out.add(f.getLabel());
            }
        }
        String mode = content.terms(a.getProductId()).map(PublishedContent.ProductTerms::beneficiaries).orElse("none");
        if ("required".equals(mode) && beneficiaries.findByApplicationIdOrderByCreatedAtAsc(a.getId()).isEmpty()) {
            out.add("Who receives the payout");
        }
        return out;
    }

    /** Health content: any answer to a health question, or a medical document (FR-S-18). */
    private boolean hasHealth(Application a) {
        return a.getHealthAnswersEnc() != null
                || documents.findByApplicationIdOrderByCreatedAtAsc(a.getId()).stream().anyMatch(d -> Boolean.TRUE.equals(d.getIsHealth()));
    }

    /**
     * The underwriter with the fewest open applications; health applications go only to
     * underwriters who hold the health-data permission (FR-S-18). Nobody suitable: unassigned,
     * waiting for one to take it.
     */
    private UUID pickUnderwriter(boolean healthContent) {
        UUID insurer = InsurerContext.require();
        Collection<String> open = ApplicationStates.WITH_INSURER;
        return staff.active(insurer, Roles.UNDERWRITER).stream()
                .filter(p -> !healthContent || health.holds(p.id(), p.role()))
                .min(Comparator.comparingLong((StaffDirectory.Person p) -> applications.countByAssignedToIdAndStatusIn(p.id(), open))
                        .thenComparing(p -> p.id().toString()))
                .map(StaffDirectory.Person::id)
                .orElse(null);
    }

    private Application own(UUID clientId, UUID id) {
        return applications.findByIdAndInsurerId(id, InsurerContext.require())
                .filter(a -> a.getClientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("application_not_found", "No such application"));
    }

    private Application editable(UUID clientId, UUID id) {
        Application a = own(clientId, id);
        if (!EDITABLE.contains(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "This application can no longer be changed");
        }
        return a;
    }

    private String title(Application a) {
        return content.terms(a.getProductId()).map(PublishedContent.ProductTerms::title).orElse("Cover");
    }

    private static void name(String value, String field, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) {
                throw ApiException.badRequest("name_required", "Enter the person's name", field);
            }
            return;
        }
        if (value.trim().length() > 60 || !value.trim().matches("[\\p{L}' .-]+")) {
            throw ApiException.badRequest("invalid_name", "Use letters only, at most 60", field);
        }
    }

    private static String e164(String phone) {
        String p = phone.replaceAll("\\s", "");
        return p.startsWith("0") ? "+256" + p.substring(1) : p;
    }

    ClientApplication view(Application a) {
        PublishedContent.ProductTerms p = content.terms(a.getProductId()).orElseThrow();
        Map<String, Object> answers = new LinkedHashMap<>(a.getAnswers());
        answers.putAll(forms.healthAnswers(a));   // the client always sees their own answers
        String nin = clients.find(a.getClientId()).map(ClientDirectory.Person::maskedNationalId).orElse(null);
        boolean showQuote = Set.of(ApplicationStates.QUOTED, ApplicationStates.CONFIRMED, ApplicationStates.SIGNED,
                ApplicationStates.ACTIVE, ApplicationStates.EXPIRED).contains(a.getStatus());
        return new ClientApplication(a.getId(), a.getNumber(), a.getProductId(), p.title(), p.category(), a.getContentVersionId(),
                a.getStatus(), ApplicationParts.clientStage(a.getStatus()), ApplicationParts.stages(a.getStatus()), answers, nin,
                parts.documents(a.getId(), true), p.beneficiaries(), parts.beneficiaries(a.getId()),
                ApplicationStates.DRAFT.equals(a.getStatus()) ? missing(a) : List.of(),
                ApplicationStates.INFO_REQUESTED.equals(a.getStatus()) ? ApplicationParts.infoRequest(a) : null,
                showQuote ? parts.currentQuote(a.getId()) : null, ApplicationParts.decline(a),
                a.getSubmittedAt(), a.getCreatedAt(), a.getUpdatedAt(), parts.renewal(a));
    }
}
