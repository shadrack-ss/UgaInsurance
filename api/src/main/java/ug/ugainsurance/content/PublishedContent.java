package ug.ugainsurance.content;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.content.domain.Card;
import ug.ugainsurance.content.domain.Check;
import ug.ugainsurance.content.domain.ContentVersion;
import ug.ugainsurance.content.domain.Product;
import ug.ugainsurance.content.infrastructure.CardRepository;
import ug.ugainsurance.content.infrastructure.CheckRepository;
import ug.ugainsurance.content.infrastructure.ContentVersionRepository;
import ug.ugainsurance.content.infrastructure.ProductRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * What clients read (FR-A-02, FR-L-01 to FR-L-07, FR-L-13): only published content, in the
 * client's language with English where a product is not translated yet (NFR-L-01). A client who
 * started a version keeps reading it after a newer one is published (SDD 3.2.1 v), so a retired
 * version stays readable by its id.
 */
@Service
@Transactional(readOnly = true)
public class PublishedContent {

    public static final String FALLBACK_LANGUAGE = "en";
    private static final Set<String> READABLE = Set.of("published", "retired");
    private static final Set<String> LANGUAGES = Set.of("en", "lg", "nyn", "sw");

    /** One product in the catalogue, with the published version a client would open and its three points to know. */
    public record CatalogueItem(UUID id, String code, String category, String businessClass, String title,
                                String summary, UUID versionId, int versionNo, String language,
                                int keyFactCards, int checks, OffsetDateTime publishedAt, List<String> threePoints) {
    }

    public record ClientCheck(UUID id, String question, List<String> options, int correctIndex, String explanation) {
    }

    public record ClientCard(UUID id, int position, String type, String eyebrow, String title, String body,
                             List<Map<String, Object>> points, String example, String clauseRef,
                             boolean keyFact, boolean critical, ClientCheck check) {
    }

    /**
     * One version's cards and checks. The answers travel with the checks so a client can answer
     * on a card already saved on the phone with no network (NFR-AV-02); these are learning checks,
     * not an exam. The full wording is fetched on its own to keep a card quick to open (NFR-P-01).
     */
    public record VersionContent(UUID versionId, UUID productId, String productCode, String category,
                                 String businessClass, String title, String summary, String language, int versionNo,
                                 String status, OffsetDateTime publishedAt, UUID currentVersionId,
                                 boolean hasPolicyWording, List<String> threePoints, List<ClientCard> cards,
                                 List<Glossary.Entry> glossary) {
    }

    /** One line of a claim's document checklist (FR-C-02); "photo" lines must be taken in the app. */
    public record ClaimCheckItem(String key, String label, String kind, boolean required, boolean photo) {
    }

    /** One kind of claim a product accepts; health types hide their details from staff without the permission. */
    public record ClaimType(String code, String label, String description, boolean health, List<ClaimCheckItem> checklist) {
    }

    /** How long a client has to report, and the kinds of claim the product takes (FR-C-01, FR-C-02). */
    public record ClaimRules(UUID productId, int noticeDays, List<ClaimType> types) {
    }

    public record Wording(UUID versionId, String title, int versionNo, String text) {
    }

    /** What applying needs to know about a product (FR-P-04, FR-P-14, FR-M-05). */
    public record ProductTerms(UUID id, String code, String name, String title, String category, String businessClass,
                               String beneficiaries, List<Map<String, Object>> paymentFrequencies,
                               boolean requiresNationalId, boolean active, UUID publishedVersionId) {
    }

    private final ProductRepository products;
    private final ContentVersionRepository versions;
    private final CardRepository cards;
    private final CheckRepository checks;
    private final Glossary glossary;

    PublishedContent(ProductRepository products, ContentVersionRepository versions, CardRepository cards,
                     CheckRepository checks, Glossary glossary) {
        this.products = products;
        this.versions = versions;
        this.cards = cards;
        this.checks = checks;
        this.glossary = glossary;
    }

    /** Active products with something published, by category then title (FR-L-01). */
    public List<CatalogueItem> catalogue(String language, String category) {
        String lang = language(language);
        UUID insurer = InsurerContext.require();
        List<CatalogueItem> items = new ArrayList<>();
        for (Product p : products.findByInsurerIdOrderByNameAsc(insurer)) {
            if (!Boolean.TRUE.equals(p.getActive())) {
                continue;
            }
            if (category != null && !category.isBlank() && !category.equals(p.getCategory())) {
                continue;
            }
            published(p.getId(), lang).ifPresent(v -> items.add(item(p, v)));
        }
        items.sort(Comparator.comparing(CatalogueItem::category).thenComparing(CatalogueItem::title));
        return items;
    }

    public CatalogueItem product(UUID productId, String language) {
        Product p = activeProduct(productId);
        ContentVersion v = published(p.getId(), language(language)).orElseThrow(PublishedContent::nothingPublished);
        return item(p, v);
    }

    /** The published cards of a product in the client's language, or English (FR-L-02, NFR-L-01). */
    public VersionContent productContent(UUID productId, String language) {
        Product p = activeProduct(productId);
        ContentVersion v = published(p.getId(), language(language)).orElseThrow(PublishedContent::nothingPublished);
        return content(v);
    }

    /** A version a client may be part-way through: published now, or published before (SDD 3.2.1 v). */
    public VersionContent version(UUID versionId) {
        return content(readable(versionId));
    }

    /** The full policy wording behind the cards (FR-L-06). */
    public Wording wording(UUID versionId) {
        ContentVersion v = readable(versionId);
        if (v.getPolicyWording() == null || v.getPolicyWording().isBlank()) {
            throw ApiException.notFound("no_wording", "The full policy wording is not available for this version");
        }
        return new Wording(v.getId(), v.getTitle(), v.getVersionNo(), v.getPolicyWording());
    }

    /** A product of this insurer, live or not, with the English or only published version's title. */
    public Optional<ProductTerms> terms(UUID productId) {
        return products.findByIdAndInsurerId(productId, InsurerContext.require()).map(p -> {
            Optional<ContentVersion> v = published(p.getId(), FALLBACK_LANGUAGE);
            return new ProductTerms(p.getId(), p.getCode(), p.getName(), v.map(ContentVersion::getTitle).orElse(p.getName()),
                    p.getCategory(), p.getBusinessClass(), p.getBeneficiaries(),
                    p.getPaymentFrequencies() == null ? List.of() : p.getPaymentFrequencies(),
                    Boolean.TRUE.equals(p.getRequiresNationalId()), Boolean.TRUE.equals(p.getActive()),
                    v.map(ContentVersion::getId).orElse(null));
        });
    }

    /** Days a client has to pay a missed instalment before cover pauses (FR-M-06). */
    /**
     * Term lines that only applied during a waiting period, for someone covered this many months
     * (FR-M-07). A product lists them as {@code [{"months": 6, "terms": ["..."]}]}.
     */
    public List<String> servedTerms(UUID productId, long monthsCovered) {
        return products.findById(productId).map(p -> p.getWaitingPeriods().stream()
                .filter(w -> w.get("months") instanceof Number m && m.intValue() <= monthsCovered)
                .flatMap(w -> w.get("terms") instanceof List<?> l ? l.stream().map(String::valueOf) : java.util.stream.Stream.empty())
                .toList()).orElse(List.of());
    }

    public int graceDays(UUID productId) {
        return products.findByIdAndInsurerId(productId, InsurerContext.require()).map(Product::getGraceDays).orElse(30);
    }

    public Optional<ClaimRules> claimRules(UUID productId) {
        return products.findByIdAndInsurerId(productId, InsurerContext.require()).map(p -> {
            List<ClaimType> types = new ArrayList<>();
            for (Map<String, Object> t : p.getClaimTypes() == null ? List.<Map<String, Object>>of() : p.getClaimTypes()) {
                List<ClaimCheckItem> items = new ArrayList<>();
                Object list = t.get("checklist");
                if (list instanceof List<?> l) {
                    for (Object o : l) {
                        if (o instanceof Map<?, ?> m) {
                            items.add(new ClaimCheckItem(String.valueOf(m.get("key")), String.valueOf(m.get("label")),
                                    m.get("kind") == null ? "document" : String.valueOf(m.get("kind")),
                                    Boolean.TRUE.equals(m.get("required")), Boolean.TRUE.equals(m.get("photo"))));
                        }
                    }
                }
                types.add(new ClaimType(String.valueOf(t.get("code")), String.valueOf(t.get("label")),
                        t.get("description") == null ? "" : String.valueOf(t.get("description")),
                        Boolean.TRUE.equals(t.get("health")), items));
            }
            return new ClaimRules(p.getId(), p.getClaimNoticeDays(), types);
        });
    }

    /** Whether a card belongs to a readable version; used when recording what a client read. */
    public Optional<VersionContent> readableVersion(UUID versionId) {
        return versions.findByIdAndInsurerId(versionId, InsurerContext.require())
                .filter(v -> READABLE.contains(v.getStatus()))
                .map(this::content);
    }

    /** Card ids of any readable version of this insurer, for anonymous reading events (FR-L-09). */
    public Set<UUID> readableCardIds(Set<UUID> cardIds) {
        if (cardIds.isEmpty()) {
            return Set.of();
        }
        UUID insurer = InsurerContext.require();
        return cards.findAllById(cardIds).stream()
                .filter(c -> insurer.equals(c.getInsurerId()) && READABLE.contains(c.getVersion().getStatus()))
                .map(Card::getId)
                .collect(Collectors.toSet());
    }

    public static String language(String language) {
        if (language == null || language.isBlank()) {
            return FALLBACK_LANGUAGE;
        }
        String l = language.trim().toLowerCase();
        if (!LANGUAGES.contains(l)) {
            throw ApiException.badRequest("unknown_language", "Choose en, lg, nyn or sw", "lang");
        }
        return l;
    }

    private Optional<ContentVersion> published(UUID productId, String language) {
        return versions.findByProductIdAndLanguageAndStatus(productId, language, "published")
                .or(() -> versions.findByProductIdAndLanguageAndStatus(productId, FALLBACK_LANGUAGE, "published"));
    }

    private Product activeProduct(UUID productId) {
        return products.findByIdAndInsurerId(productId, InsurerContext.require())
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .orElseThrow(() -> ApiException.notFound("product_not_found", "No such product"));
    }

    private ContentVersion readable(UUID versionId) {
        return versions.findByIdAndInsurerId(versionId, InsurerContext.require())
                .filter(v -> READABLE.contains(v.getStatus()))
                .orElseThrow(() -> ApiException.notFound("version_not_found", "No such published content"));
    }

    private static ApiException nothingPublished() {
        return ApiException.notFound("not_published", "This product has no published cards yet");
    }

    private CatalogueItem item(Product p, ContentVersion v) {
        List<Card> list = cards.findByVersionIdOrderByPositionAsc(v.getId());
        int keyFacts = (int) list.stream().filter(c -> Boolean.TRUE.equals(c.getIsKeyFact())).count();
        int checkCount = checks.findByCardIdIn(list.stream().map(Card::getId).toList()).size();
        return new CatalogueItem(p.getId(), p.getCode(), p.getCategory(), p.getBusinessClass(), v.getTitle(),
                p.getSummary(), v.getId(), v.getVersionNo(), v.getLanguage(), keyFacts, checkCount, v.getPublishedAt(),
                v.getThreePoints() == null ? List.of() : v.getThreePoints());
    }

    private VersionContent content(ContentVersion v) {
        Product p = v.getProduct();
        List<Card> list = cards.findByVersionIdOrderByPositionAsc(v.getId());
        Map<UUID, Check> byCard = checks.findByCardIdIn(list.stream().map(Card::getId).toList()).stream()
                .collect(Collectors.toMap(c -> c.getCard().getId(), Function.identity()));
        List<ClientCard> out = list.stream().map(c -> {
            Check k = byCard.get(c.getId());
            ClientCheck check = k == null ? null
                    : new ClientCheck(k.getId(), k.getQuestion(), k.getOptions(), k.getCorrectIndex(), k.getExplanation());
            return new ClientCard(c.getId(), c.getPosition(), c.getType(), c.getEyebrow(), c.getTitle(), c.getBody(),
                    c.getPoints() == null ? List.of() : c.getPoints(), c.getExample(), c.getClauseRef(),
                    Boolean.TRUE.equals(c.getIsKeyFact()), Boolean.TRUE.equals(c.getCritical()), check);
        }).toList();
        UUID current = versions.findByProductIdAndLanguageAndStatus(p.getId(), v.getLanguage(), "published")
                .map(ContentVersion::getId).orElse(null);
        return new VersionContent(v.getId(), p.getId(), p.getCode(), p.getCategory(), p.getBusinessClass(), v.getTitle(),
                p.getSummary(), v.getLanguage(), v.getVersionNo(), v.getStatus(), v.getPublishedAt(), current,
                v.getPolicyWording() != null && !v.getPolicyWording().isBlank(),
                v.getThreePoints() == null ? List.of() : v.getThreePoints(), out,
                glossary.forCards(v.getLanguage(), p.getId(), out));
    }
}
