package ug.ugainsurance.content;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.ContentViews.ProductInput;
import ug.ugainsurance.content.ContentViews.ProductRow;
import ug.ugainsurance.content.ContentViews.VersionRef;
import ug.ugainsurance.content.domain.ContentVersion;
import ug.ugainsurance.content.domain.Product;
import ug.ugainsurance.content.infrastructure.ContentVersionRepository;
import ug.ugainsurance.content.infrastructure.ProductRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The insurer's products (Figma 103). The client-facing text is in content versions. */
@Service
public class Products {

    static final Set<String> CATEGORIES = Set.of("motor", "fire_property", "marine", "personal_accident", "health",
            "life", "funeral", "agriculture", "micro");
    static final List<String> FREQUENCIES = List.of("monthly", "quarterly", "half_yearly", "yearly");

    private final ProductRepository products;
    private final ContentVersionRepository versions;
    private final AuditLog audit;
    private final ProductChanges changes;

    public Products(ProductRepository products, ContentVersionRepository versions, AuditLog audit,
            @org.springframework.context.annotation.Lazy ProductChanges changes) {
        this.products = products;
        this.versions = versions;
        this.audit = audit;
        this.changes = changes;
    }

    @Transactional(readOnly = true)
    public List<ProductRow> list() {
        return products.findByInsurerIdOrderByNameAsc(InsurerContext.require()).stream().map(this::row).toList();
    }

    @Transactional
    public ProductRow create(Actor actor, ProductInput in) {
        Roles.require(actor, Roles.ADMINISTRATOR, Roles.CONTENT_EDITOR);
        String code = in.code() == null ? "" : in.code().trim().toLowerCase().replaceAll("[^a-z0-9]+", "-");
        if (code.isBlank() || code.length() > 40) {
            throw ApiException.badRequest("code_required", "Give the product a short code, like motor-tp", "code");
        }
        if (products.existsByInsurerIdAndCode(InsurerContext.require(), code)) {
            throw ApiException.conflict("code_taken", "Another product already uses this code");
        }
        validate(in);
        Product p = new Product();
        p.setInsurerId(InsurerContext.require());
        p.setCode(code);
        apply(p, in);
        products.saveAndFlush(p);
        audit.record(actor, "product_created", "products", p.getId(), Map.of("code", code));
        return row(p);
    }

    /**
     * Changes a product. Before it has published content no client sees it, so the change applies
     * at once. After that it is client-facing: the change becomes a new version that compliance
     * approves and that applies from its publish date (FR-S-10).
     */
    @Transactional
    public ProductRow update(Actor actor, java.util.UUID id, ProductInput in) {
        Roles.require(actor, Roles.ADMINISTRATOR, Roles.CONTENT_EDITOR);
        Product p = products.findByIdAndInsurerId(id, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("product_not_found", "No such product"));
        validate(in);
        boolean live = !versions.findByProductIdAndLanguageOrderByVersionNoDesc(p.getId(), "en").stream()
                .filter(v -> Set.of("published", "retired").contains(v.getStatus())).toList().isEmpty();
        if (!live) {
            apply(p, in);
            audit.record(actor, "product_updated", "products", p.getId(), Map.of());
            return row(p);
        }
        changes.propose(p, in, actor);
        return row(p);
    }

    /** Applies an approved change (called by {@link ProductChanges}). */
    void applyApproved(java.util.UUID productId, Map<String, Object> payload) {
        Product p = products.findById(productId).orElseThrow();
        apply(p, ProductChanges.input(payload));
    }

    private static void validate(ProductInput in) {
        if (in.name() == null || in.name().isBlank() || in.name().trim().length() > 80) {
            throw ApiException.badRequest("name_required", "Name the product (at most 80 characters)", "name");
        }
        if (in.summary() != null && in.summary().trim().length() > 120) {
            throw ApiException.badRequest("summary_too_long", "Keep the line for lists to 120 characters", "summary");
        }
        if (!CATEGORIES.contains(in.category())) {
            throw ApiException.badRequest("invalid_category", "Choose a category", "category");
        }
        if (!Set.of("general", "life").contains(in.businessClass())) {
            throw ApiException.badRequest("invalid_class", "Choose general or life business", "businessClass");
        }
        if (in.claimNoticeDays() != null && (in.claimNoticeDays() < 1 || in.claimNoticeDays() > 365)) {
            throw ApiException.badRequest("invalid_notice_days", "Days to report a claim must be 1 to 365", "claimNoticeDays");
        }
        if (in.graceDays() != null && (in.graceDays() < 0 || in.graceDays() > 180)) {
            throw ApiException.badRequest("invalid_grace", "Grace days must be 0 to 180", "graceDays");
        }
        if (in.pauseDays() != null && (in.pauseDays() < 0 || in.pauseDays() > 365)) {
            throw ApiException.badRequest("invalid_pause", "Pause days must be 0 to 365", "pauseDays");
        }
        if (in.cancelAfterDays() != null && (in.cancelAfterDays() < 0 || in.cancelAfterDays() > 730)) {
            throw ApiException.badRequest("invalid_cancel", "Days before cancelling must be 0 to 730", "cancelAfterDays");
        }
        if (in.claimTypes() != null) {
            cleanClaimTypes(in.claimTypes());
        }
        if (in.paymentFrequencies() == null || in.paymentFrequencies().isEmpty()) {
            throw ApiException.badRequest("frequency_required", "Choose at least one way to pay", "paymentFrequencies");
        }
        for (String f : in.paymentFrequencies()) {
            if (!FREQUENCIES.contains(f)) {
                throw ApiException.badRequest("invalid_frequency", "Unknown payment frequency " + f, "paymentFrequencies");
            }
        }
    }

    private static void apply(Product p, ProductInput in) {
        validate(in);
        p.setName(in.name().trim());
        p.setSummary(in.summary() == null || in.summary().isBlank() ? null : in.summary().trim());
        p.setCategory(in.category());
        p.setBusinessClass(in.businessClass());
        p.setClaimNoticeDays(in.claimNoticeDays() == null ? 30 : in.claimNoticeDays());
        List<Map<String, Object>> freq = new ArrayList<>();
        for (String f : in.paymentFrequencies()) {
            freq.add(Map.of("frequency", f, "enabled", true));
        }
        p.setPaymentFrequencies(freq);
        // The payment rules and claim types are left as they are when a request does not carry them
        if (in.graceDays() != null) {
            p.setGraceDays(in.graceDays());
        }
        if (in.pauseDays() != null) {
            p.setPauseDays(in.pauseDays());
        }
        if (in.cancelAfterDays() != null) {
            p.setCancelAfterDays(in.cancelAfterDays());
        }
        if (in.claimTypes() != null) {
            p.setClaimTypes(cleanClaimTypes(in.claimTypes()));
        }
    }

    /** Most claim types a product can have, and checklist lines per type: more than this is a form nobody finishes. */
    static final int MAX_CLAIM_TYPES = 12;
    static final int MAX_CHECKLIST = 15;

    /**
     * Checks the claim types the dashboard sends and keeps only the fields the app reads, so a stray key never reaches the
     * database. A checklist line with {@code photo} must be taken in the app, so it carries time and place (FR-C-03).
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> cleanClaimTypes(List<Map<String, Object>> types) {
        if (types.size() > MAX_CLAIM_TYPES) {
            throw ApiException.badRequest("too_many_claim_types", "A product can have at most " + MAX_CLAIM_TYPES + " claim types", "claimTypes");
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> codes = new java.util.HashSet<>();
        for (Map<String, Object> t : types) {
            String code = text(t.get("code"));
            String label = text(t.get("label"));
            if (!code.matches("^[a-z][a-z0-9_]{1,39}$") || !codes.add(code)) {
                throw ApiException.badRequest("invalid_claim_type", "Each claim type needs its own short code of lowercase letters, digits and _", "claimTypes");
            }
            if (label.isEmpty() || label.length() > 100) {
                throw ApiException.badRequest("invalid_claim_type", "Each claim type needs a label of up to 100 characters", "claimTypes");
            }
            List<Map<String, Object>> list = t.get("checklist") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
            if (list.size() > MAX_CHECKLIST) {
                throw ApiException.badRequest("too_many_documents", "A claim type can ask for at most " + MAX_CHECKLIST + " documents", "claimTypes");
            }
            List<Map<String, Object>> checklist = new ArrayList<>();
            Set<String> keys = new java.util.HashSet<>();
            for (Map<String, Object> c : list) {
                String key = text(c.get("key"));
                String line = text(c.get("label"));
                if (!key.matches("^[a-z][a-z0-9_]{0,39}$") || !keys.add(key) || line.isEmpty() || line.length() > 160) {
                    throw ApiException.badRequest("invalid_document", "Each document needs its own key and a label of up to 160 characters", "claimTypes");
                }
                Map<String, Object> item = new java.util.LinkedHashMap<>();
                item.put("key", key);
                item.put("label", line);
                item.put("kind", text(c.get("kind")).isEmpty() ? "other" : text(c.get("kind")));
                item.put("required", Boolean.TRUE.equals(c.get("required")));
                if (Boolean.TRUE.equals(c.get("photo"))) {
                    item.put("photo", true);
                }
                checklist.add(item);
            }
            Map<String, Object> type = new java.util.LinkedHashMap<>();
            type.put("code", code);
            type.put("label", label);
            type.put("health", Boolean.TRUE.equals(t.get("health")));
            type.put("description", text(t.get("description")));
            type.put("checklist", checklist);
            out.add(type);
        }
        return out;
    }

    private static String text(Object o) {
        return o instanceof String s ? s.trim() : "";
    }

    private ProductRow row(Product p) {
        List<ContentVersion> all = p.getId() == null ? List.of() : versions.findByProductIdAndLanguageOrderByVersionNoDesc(p.getId(), "en");
        Optional<ContentVersion> live = all.stream().filter(v -> "published".equals(v.getStatus())).findFirst();
        Optional<ContentVersion> open = all.stream().filter(v -> Set.of("draft", "in_review", "approved").contains(v.getStatus())).findFirst();
        List<String> freq = p.getPaymentFrequencies().stream().filter(m -> !Boolean.FALSE.equals(m.get("enabled")))
                .map(m -> String.valueOf(m.get("frequency"))).sorted((a, b) -> FREQUENCIES.indexOf(a) - FREQUENCIES.indexOf(b)).toList();
        return new ProductRow(p.getId(), p.getCode(), p.getName(), p.getSummary(), p.getCategory(), p.getBusinessClass(),
                p.getClaimNoticeDays(), freq, live.map(Products::ref).orElse(null), open.map(Products::ref).orElse(null),
                p.getId() == null ? null : changes.pending(p.getId()).orElse(null), p.getGraceDays(), p.getPauseDays(),
                p.getCancelAfterDays(), p.getClaimTypes());
    }

    static VersionRef ref(ContentVersion v) {
        return new VersionRef(v.getId(), v.getVersionNo(), v.getStatus(), v.getPublishedAt(), v.getSubmittedAt());
    }
}
