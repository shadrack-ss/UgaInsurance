package ug.ugainsurance.content;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.ContentViews.CardInput;
import ug.ugainsurance.content.ContentViews.CardSide;
import ug.ugainsurance.content.ContentViews.CardView;
import ug.ugainsurance.content.ContentViews.CheckInput;
import ug.ugainsurance.content.ContentViews.ChecklistItem;
import ug.ugainsurance.content.ContentViews.FlagView;
import ug.ugainsurance.content.ContentViews.Person;
import ug.ugainsurance.content.ContentViews.VersionMeta;
import ug.ugainsurance.content.ContentViews.VersionRef;
import ug.ugainsurance.content.ContentViews.VersionView;
import ug.ugainsurance.content.domain.Card;
import ug.ugainsurance.content.domain.Check;
import ug.ugainsurance.content.domain.ContentFlag;
import ug.ugainsurance.content.domain.ContentVersion;
import ug.ugainsurance.content.domain.Product;
import ug.ugainsurance.content.infrastructure.CardRepository;
import ug.ugainsurance.content.infrastructure.CheckRepository;
import ug.ugainsurance.content.infrastructure.ContentFlagRepository;
import ug.ugainsurance.content.infrastructure.ContentVersionRepository;
import ug.ugainsurance.content.infrastructure.ProductRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.StaffDirectory;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Writing, reviewing and publishing policy content (SRS FR-S-04, FR-S-08; SDD 3.2.1).
 * Draft → In review → Approved → Published → Retired. The content editor writes and submits;
 * the compliance officer, never the same person, resolves conflict flags and approves. A
 * published version is frozen (the database refuses changes) and any edit starts a new draft,
 * so every past confirmation still shows exactly what the client saw.
 */
@Service
public class ContentAuthoring {

    /**
     * The kinds of card an editor can pick. The {@code cards} table check lists the same words.
     */
    static final Set<String> CARD_TYPES = Set.of("covered", "not_covered", "limit", "waiting_period", "excess",
            "how_to_claim", "rights", "general");

    private final ProductRepository products;
    private final ContentVersionRepository versions;
    private final CardRepository cards;
    private final CheckRepository checks;
    private final ContentFlagRepository flags;
    private final StaffDirectory directory;
    private final AuditLog audit;

    public ContentAuthoring(ProductRepository products, ContentVersionRepository versions, CardRepository cards,
            CheckRepository checks, ContentFlagRepository flags, StaffDirectory directory, AuditLog audit) {
        this.products = products;
        this.versions = versions;
        this.cards = cards;
        this.checks = checks;
        this.flags = flags;
        this.directory = directory;
        this.audit = audit;
    }

    // ---------- editor ----------

    /** A new draft, copied from the newest version so the editor changes only what changed. */
    @Transactional
    public VersionView newDraft(Actor actor, UUID productId, String language) {
        Roles.require(actor, Roles.CONTENT_EDITOR);
        Product product = products.findByIdAndInsurerId(productId, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("product_not_found", "No such product"));
        String lang = language == null || language.isBlank() ? "en" : language;
        List<ContentVersion> existing = versions.findByProductIdAndLanguageOrderByVersionNoDesc(productId, lang);
        if (existing.stream().anyMatch(v -> Set.of("draft", "in_review", "approved").contains(v.getStatus()))) {
            throw ApiException.conflict("draft_exists", "This product already has a version being worked on");
        }
        ContentVersion from = existing.isEmpty() ? null : existing.getFirst();
        ContentVersion v = new ContentVersion();
        v.setInsurerId(product.getInsurerId());
        v.setProduct(product);
        v.setLanguage(lang);
        v.setVersionNo(versions.maxVersionNo(productId, lang) + 1);
        v.setTitle(from == null ? product.getName() : from.getTitle());
        v.setPolicyWording(from == null ? null : from.getPolicyWording());
        v.setThreePoints(from == null ? new ArrayList<>() : new ArrayList<>(from.getThreePoints()));
        v.setCreatedById(actor.id());
        versions.saveAndFlush(v);
        if (from != null) {
            List<Card> old = cards.findByVersionIdOrderByPositionAsc(from.getId());
            Map<UUID, Check> oldChecks = checksByCard(old);
            List<CardInput> copy = old.stream().map(c -> input(c, oldChecks.get(c.getId()))).toList();
            insertCards(v, copy);
        }
        audit.record(actor, "content_draft_created", "content_versions", v.getId(),
                Map.of("versionNo", v.getVersionNo(), "copiedFrom", from == null ? "none" : String.valueOf(from.getVersionNo())));
        return view(v);
    }

    @Transactional
    public VersionView updateMeta(Actor actor, UUID versionId, VersionMeta meta) {
        Roles.require(actor, Roles.CONTENT_EDITOR);
        ContentVersion v = draft(versionId);
        if (meta.title() == null || meta.title().isBlank()) {
            throw ApiException.badRequest("title_required", "Give the product a title clients will see", "title");
        }
        if (meta.title().trim().length() > 80) {
            throw ApiException.badRequest("title_too_long", "Keep the title to 80 characters", "title");
        }
        if (meta.policyWording() != null && meta.policyWording().length() > 200_000) {
            throw ApiException.badRequest("wording_too_long", "The policy wording is too long to store", "policyWording");
        }
        v.setTitle(meta.title().trim());
        v.setPolicyWording(meta.policyWording());
        List<String> points = meta.threePoints() == null ? List.of() : meta.threePoints().stream()
                .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (points.size() > 3) {
            throw ApiException.badRequest("too_many_points", "The finish screen shows three points", "threePoints");
        }
        if (points.stream().anyMatch(p -> p.length() > 120)) {
            throw ApiException.badRequest("point_too_long", "Keep each point to 120 characters", "threePoints");
        }
        v.setThreePoints(new ArrayList<>(points));
        return view(v);
    }

    /** Replaces every card of a draft (SDD 3.4.2: PUT .../cards). */
    @Transactional
    public VersionView replaceCards(Actor actor, UUID versionId, List<CardInput> input) {
        Roles.require(actor, Roles.CONTENT_EDITOR);
        ContentVersion v = draft(versionId);
        if (input.size() > 40) {
            throw ApiException.badRequest("too_many_cards", "A version has at most 40 cards", "cards");
        }
        for (int i = 0; i < input.size(); i++) {
            validate(input.get(i), i + 1);
        }
        flags.deleteByVersion(v.getId());
        List<Card> old = cards.findByVersionIdOrderByPositionAsc(v.getId());
        checks.deleteAll(checks.findByCardIdIn(old.stream().map(Card::getId).toList()));
        checks.flush();
        cards.deleteAll(old);
        cards.flush();
        insertCards(v, input);
        v.setUpdatedAt(OffsetDateTime.now());
        audit.record(actor, "content_cards_saved", "content_versions", v.getId(), Map.of("cards", input.size()));
        return view(v);
    }

    /** Draft → In review, if the checklist passes; conflict flags are worked out now. */
    @Transactional
    public VersionView submit(Actor actor, UUID versionId) {
        Roles.require(actor, Roles.CONTENT_EDITOR);
        ContentVersion v = draft(versionId);
        List<Card> list = cards.findByVersionIdOrderByPositionAsc(v.getId());
        List<Checklist.Item> failing = Checklist.evaluate(v, list, checksByCard(list), List.of(), true).stream()
                .filter(i -> !i.ok() && !Checklist.REVIEW_ITEMS.contains(i.key())).toList();
        if (!failing.isEmpty()) {
            throw ApiException.unprocessable("checklist_incomplete",
                    failing.stream().map(i -> i.label() + (i.detail() == null ? "" : " (" + i.detail() + ")"))
                            .collect(Collectors.joining("; ")), failing.getFirst().key());
        }
        flags.deleteByVersion(v.getId());
        for (ConflictFinder.Conflict c : ConflictFinder.find(list)) {
            ContentFlag f = new ContentFlag();
            f.setInsurerId(v.getInsurerId());
            f.setVersion(v);
            f.setTerm(c.term());
            f.setCoveredCard(c.covered());
            f.setNotCoveredCard(c.notCovered());
            flags.save(f);
        }
        v.setStatus("in_review");
        v.setPlainLanguageReviewedById(null);
        v.setPlainLanguageReviewedAt(null);
        v.setSubmittedById(actor.id());
        v.setSubmittedAt(OffsetDateTime.now());
        v.setReviewNote(null);
        versions.flush();
        audit.record(actor, "content_submitted", "content_versions", v.getId(), Map.of("versionNo", v.getVersionNo()));
        return view(v);
    }

    // ---------- compliance ----------

    @Transactional
    public VersionView resolveFlag(Actor actor, UUID versionId, UUID flagId, String resolution, String note) {
        Roles.require(actor, Roles.COMPLIANCE_OFFICER);
        ContentVersion v = inReview(versionId);
        notOwnWork(actor, v);
        if (!Set.of("keep_covered", "keep_not_covered").contains(resolution)) {
            throw ApiException.badRequest("invalid_resolution", "Keep it as covered or as not covered, or send the version back", "resolution");
        }
        ContentFlag f = flags.findById(flagId).filter(x -> x.getVersion().getId().equals(v.getId()))
                .orElseThrow(() -> ApiException.notFound("flag_not_found", "No such flag on this version"));
        f.setStatus("resolved");
        f.setResolution(resolution);
        f.setNote(note == null || note.isBlank() ? null : note.trim());
        f.setResolvedById(actor.id());
        f.setResolvedAt(OffsetDateTime.now());
        audit.record(actor, "content_flag_resolved", "content_versions", v.getId(), Map.of("term", f.getTerm(), "resolution", resolution));
        return view(v);
    }

    /**
     * The reviewer confirms every card reads plainly (NFR-U-01). Done by the compliance officer
     * who reviews the version, never by its writer; needed before it can be approved.
     */
    @Transactional
    public VersionView plainLanguageReviewed(Actor actor, UUID versionId, boolean done) {
        Roles.require(actor, Roles.COMPLIANCE_OFFICER);
        ContentVersion v = inReview(versionId);
        notOwnWork(actor, v);
        v.setPlainLanguageReviewedById(done ? actor.id() : null);
        v.setPlainLanguageReviewedAt(done ? OffsetDateTime.now() : null);
        audit.record(actor, done ? "content_plain_language_reviewed" : "content_plain_language_review_undone",
                "content_versions", v.getId(), Map.of("versionNo", v.getVersionNo()));
        return view(v);
    }

    /** In review → Draft, with a note the editor sees. */
    @Transactional
    public VersionView sendBack(Actor actor, UUID versionId, String note) {
        Roles.require(actor, Roles.COMPLIANCE_OFFICER);
        ContentVersion v = inReview(versionId);
        if (note == null || note.isBlank() || note.length() > 2000) {
            throw ApiException.badRequest("note_required", "Tell the editor what to change (at most 2,000 characters)", "note");
        }
        v.setStatus("draft");
        v.setReviewNote(note.trim());
        v.setSentBackById(actor.id());
        v.setSentBackAt(OffsetDateTime.now());
        audit.record(actor, "content_sent_back", "content_versions", v.getId(), Map.of("versionNo", v.getVersionNo()));
        return view(v);
    }

    /**
     * In review → Approved, by a compliance officer who neither wrote nor submitted it, once every
     * flag is resolved. Published at once, or at {@code publishAt} by the publishing job.
     */
    @Transactional
    public VersionView approve(Actor actor, UUID versionId, OffsetDateTime publishAt) {
        Roles.require(actor, Roles.COMPLIANCE_OFFICER);
        ContentVersion v = inReview(versionId);
        notOwnWork(actor, v);
        List<Card> list = cards.findByVersionIdOrderByPositionAsc(v.getId());
        List<Checklist.Item> failing = Checklist.evaluate(v, list, checksByCard(list), flags.findByVersionIdOrderByCreatedAtAsc(v.getId()), true)
                .stream().filter(i -> !i.ok()).toList();
        if (!failing.isEmpty()) {
            throw ApiException.unprocessable("checklist_incomplete",
                    failing.stream().map(Checklist.Item::label).collect(Collectors.joining("; ")), failing.getFirst().key());
        }
        OffsetDateTime now = OffsetDateTime.now();
        v.setStatus("approved");
        v.setApprovedById(actor.id());
        v.setApprovedAt(now);
        v.setPublishAt(publishAt == null || !publishAt.isAfter(now) ? null : publishAt);
        versions.flush();
        audit.record(actor, "content_approved", "content_versions", v.getId(), Map.of("versionNo", v.getVersionNo()));
        if (v.getPublishAt() == null) {
            publish(v, actor);
        }
        return view(v);
    }

    /** Approved versions whose publish date has come; called by {@link ContentPublishJob}. */
    @Transactional
    public int publishDue() {
        List<ContentVersion> due = versions.findByStatusAndPublishAtLessThanEqual("approved", OffsetDateTime.now());
        due.forEach(v -> InsurerContext.callAs(v.getInsurerId(), () -> {
            publish(v, Actor.SYSTEM);
            return null;
        }));
        return due.size();
    }

    private void publish(ContentVersion v, Actor actor) {
        versions.findByProductIdAndLanguageAndStatus(v.getProduct().getId(), v.getLanguage(), "published").ifPresent(old -> {
            old.setStatus("retired");
            old.setRetiredAt(OffsetDateTime.now());
            versions.saveAndFlush(old);
            audit.record(actor, "content_retired", "content_versions", old.getId(), Map.of("versionNo", old.getVersionNo()));
        });
        v.setStatus("published");
        v.setPublishedAt(OffsetDateTime.now());
        versions.saveAndFlush(v);
        audit.record(actor, "content_published", "content_versions", v.getId(), Map.of("versionNo", v.getVersionNo()));
    }

    // ---------- reading ----------

    @Transactional(readOnly = true)
    public VersionView get(UUID versionId) {
        return view(version(versionId));
    }

    /** Versions waiting for compliance (the review queue). */
    @Transactional(readOnly = true)
    public List<VersionView> inReview() {
        return versions.findByInsurerIdAndStatusOrderBySubmittedAtAsc(InsurerContext.require(), "in_review").stream()
                .map(this::view).toList();
    }

    // ---------- helpers ----------

    private void insertCards(ContentVersion v, List<CardInput> input) {
        int pos = 1;
        for (CardInput in : input) {
            Card c = new Card();
            c.setInsurerId(v.getInsurerId());
            c.setVersion(v);
            c.setPosition(pos++);
            c.setType(in.type());
            c.setEyebrow(blankToNull(in.eyebrow()));
            c.setTitle(in.title().trim());
            c.setBody(in.body() == null ? "" : in.body().trim());
            c.setPoints(in.points() == null ? new ArrayList<>() : new ArrayList<>(in.points()));
            c.setExample(blankToNull(in.example()));
            c.setClauseRef(blankToNull(in.clauseRef()));
            boolean critical = Boolean.TRUE.equals(in.critical());
            c.setIsKeyFact(critical || !Boolean.FALSE.equals(in.keyFact()));
            c.setCritical(critical);
            cards.save(c);
            if (in.check() != null && critical) {
                Check k = new Check();
                k.setInsurerId(v.getInsurerId());
                k.setCard(c);
                k.setQuestion(in.check().question().trim());
                k.setOptions(new ArrayList<>(in.check().options().stream().map(String::trim).toList()));
                k.setCorrectIndex(in.check().correctIndex());
                k.setExplanation(in.check().explanation().trim());
                checks.save(k);
            }
        }
        cards.flush();
    }

    private static void validate(CardInput in, int position) {
        String where = "cards[" + (position - 1) + "]";
        if (!CARD_TYPES.contains(in.type())) {
            throw ApiException.badRequest("invalid_card_type", "Card " + position + ": choose a card type", where + ".type");
        }
        if (in.title() == null || in.title().isBlank() || in.title().trim().length() > 60) {
            throw ApiException.badRequest("invalid_title", "Card " + position + ": a headline of 1 to 60 characters", where + ".title");
        }
        for (Map<String, Object> p : in.points() == null ? List.<Map<String, Object>>of() : in.points()) {
            if (!CardText.TONES.contains(String.valueOf(p.get("tone")))) {
                throw ApiException.badRequest("invalid_point", "Card " + position + ": each point needs a tone", where + ".points");
            }
            if (p.keySet().stream().anyMatch(k -> !Set.of("tone", "label", "text").contains(k))
                    || String.valueOf(p.get("label")).length() > 80 || String.valueOf(p.get("text")).length() > 300) {
                throw ApiException.badRequest("invalid_point", "Card " + position + ": a point has a tone, a short label and its text", where + ".points");
            }
        }
        if ((in.eyebrow() != null && in.eyebrow().length() > 60) || (in.clauseRef() != null && in.clauseRef().length() > 120)) {
            throw ApiException.badRequest("field_too_long", "Card " + position + ": eyebrow up to 60 and clauses up to 120 characters", where);
        }
        if (in.points() != null && in.points().size() > 8) {
            throw ApiException.badRequest("too_many_points", "Card " + position + ": at most 8 points", where + ".points");
        }
        int words = CardText.words(in.body(), in.points(), in.example());
        if (words > 60) {
            throw ApiException.unprocessable("too_many_words",
                    "Card " + position + " has " + words + " words; keep it to 60 or fewer", where);
        }
        CheckInput k = in.check();
        if (k != null && Boolean.TRUE.equals(in.critical())) {
            if (k.question() == null || k.question().isBlank() || k.explanation() == null || k.explanation().isBlank()
                    || k.question().length() > 300 || k.explanation().length() > 500
                    || (k.options() != null && k.options().stream().anyMatch(o -> o != null && o.length() > 120))) {
                throw ApiException.badRequest("invalid_check", "Card " + position + ": the check needs a question and an explanation", where + ".check");
            }
            if (k.options() == null || k.options().size() < 2 || k.options().size() > 3
                    || k.options().stream().anyMatch(o -> o == null || o.isBlank())) {
                throw ApiException.badRequest("invalid_check", "Card " + position + ": a check has two or three answers", where + ".check.options");
            }
            if (k.correctIndex() == null || k.correctIndex() < 0 || k.correctIndex() >= k.options().size()) {
                throw ApiException.badRequest("invalid_check", "Card " + position + ": mark the right answer", where + ".check.correctIndex");
            }
        }
    }

    private ContentVersion version(UUID id) {
        return versions.findByIdAndInsurerId(id, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("version_not_found", "No such content version"));
    }

    private ContentVersion draft(UUID id) {
        ContentVersion v = version(id);
        if (!"draft".equals(v.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "not_a_draft",
                    "Version " + v.getVersionNo() + " is " + v.getStatus().replace('_', ' ') + " and cannot be edited");
        }
        return v;
    }

    private ContentVersion inReview(UUID id) {
        ContentVersion v = version(id);
        if (!"in_review".equals(v.getStatus())) {
            throw ApiException.conflict("not_in_review", "This version is not waiting for review");
        }
        return v;
    }

    /** Nobody approves their own work (SDD 2.6, 5.2.2). */
    private static void notOwnWork(Actor actor, ContentVersion v) {
        if (actor.id().equals(v.getCreatedById()) || actor.id().equals(v.getSubmittedById())) {
            throw ApiException.forbidden("own_content", "You wrote or submitted this version, so someone else must review it");
        }
    }

    private Map<UUID, Check> checksByCard(List<Card> list) {
        return checks.findByCardIdIn(list.stream().map(Card::getId).toList()).stream()
                .collect(Collectors.toMap(k -> k.getCard().getId(), Function.identity()));
    }

    private static CardInput input(Card c, Check k) {
        return new CardInput(c.getType(), c.getEyebrow(), c.getTitle(), c.getBody(), c.getPoints(), c.getExample(),
                c.getClauseRef(), c.getIsKeyFact(), c.getCritical(),
                k == null ? null : new CheckInput(k.getQuestion(), k.getOptions(), k.getCorrectIndex(), k.getExplanation()));
    }

    private VersionView view(ContentVersion v) {
        List<Card> list = cards.findByVersionIdOrderByPositionAsc(v.getId());
        Map<UUID, Check> byCard = checksByCard(list);
        List<ContentFlag> flagList = flags.findByVersionIdOrderByCreatedAtAsc(v.getId());
        boolean flagsComputed = !"draft".equals(v.getStatus());

        Set<UUID> people = new HashSet<>();
        people.add(v.getCreatedById());
        people.add(v.getSubmittedById());
        people.add(v.getApprovedById());
        people.add(v.getSentBackById());
        flagList.forEach(f -> people.add(f.getResolvedById()));
        people.remove(null);
        Map<UUID, StaffDirectory.Person> names = directory.findAll(people);

        List<CardView> cardViews = list.stream().map(c -> {
            Check k = byCard.get(c.getId());
            return new CardView(c.getId(), c.getPosition(), c.getType(), c.getEyebrow(), c.getTitle(), c.getBody(),
                    c.getPoints(), c.getExample(), c.getClauseRef(), c.getIsKeyFact(), c.getCritical(), CardText.words(c),
                    k == null ? null : new CheckInput(k.getQuestion(), k.getOptions(), k.getCorrectIndex(), k.getExplanation()));
        }).toList();
        List<FlagView> flagViews = flagList.stream().map(f -> new FlagView(f.getId(), f.getTerm(), f.getStatus(), f.getResolution(),
                f.getNote(), side(f.getCoveredCard(), true, f.getTerm()), side(f.getNotCoveredCard(), false, f.getTerm()),
                person(names.get(f.getResolvedById())), f.getResolvedAt())).toList();
        List<ChecklistItem> checklist = Checklist.evaluate(v, list, byCard, flagList, flagsComputed).stream()
                .map(i -> new ChecklistItem(i.key(), i.label(), i.ok(), i.detail())).toList();
        List<VersionRef> history = versions.findByProductIdAndLanguageOrderByVersionNoDesc(v.getProduct().getId(), v.getLanguage())
                .stream().filter(o -> !o.getId().equals(v.getId())).map(Products::ref).toList();

        int words = list.stream().mapToInt(c -> CardText.words(c) + CardText.count(c.getTitle())).sum();
        int keyFacts = (int) list.stream().filter(Card::getIsKeyFact).count();
        return new VersionView(v.getId(), v.getProduct().getId(), v.getProduct().getName(), v.getLanguage(), v.getVersionNo(),
                v.getStatus(), v.getTitle(), v.getPolicyWording(), v.getThreePoints(),
                person(names.get(v.getCreatedById())), person(names.get(v.getSubmittedById())), v.getSubmittedAt(),
                person(names.get(v.getApprovedById())), v.getApprovedAt(), v.getPublishedAt(), v.getPublishAt(),
                v.getReviewNote(), person(names.get(v.getSentBackById())), v.getSentBackAt(), v.getUpdatedAt(),
                keyFacts, list.size() - keyFacts, byCard.size(), Math.max(1, (int) Math.ceil(words / 120.0 + byCard.size() * 0.25)),
                cardViews, flagViews, checklist, history);
    }

    private static CardSide side(Card c, boolean covered, String term) {
        String text = CardText.containing(covered ? CardText.covered(c) : CardText.notCovered(c), term);
        return new CardSide(c.getId(), c.getPosition(), c.getTitle(), text);
    }

    private static Person person(StaffDirectory.Person p) {
        return p == null ? null : new Person(p.id(), p.name(), p.role());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
