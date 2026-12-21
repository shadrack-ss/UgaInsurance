package ug.ugainsurance.content;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.configuration.ConfigChanges;
import ug.ugainsurance.content.ContentViews.PendingChange;
import ug.ugainsurance.content.ContentViews.ProductInput;
import ug.ugainsurance.content.domain.Product;
import ug.ugainsurance.content.infrastructure.ProductRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.ApprovalHandler;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.Approvals;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Changes to a live product (SRS FR-S-10): versioned in config_version, approved by a compliance
 * officer who did not ask for them, and applied from their publish date. The publishing job
 * applies changes dated in the future.
 */
@Component
public class ProductChanges implements ApprovalHandler {

    static final String KIND = "product_rules";
    static final String ACTION = "config_publish";

    private final ConfigChanges changes;
    private final Approvals approvals;
    private final ProductRepository products;
    private final Products productService;
    private final AuditLog audit;

    public ProductChanges(ConfigChanges changes, @org.springframework.context.annotation.Lazy Approvals approvals,
            ProductRepository products, Products productService, AuditLog audit) {
        this.changes = changes;
        this.approvals = approvals;
        this.products = products;
        this.productService = productService;
        this.audit = audit;
    }

    @Transactional
    void propose(Product p, ProductInput in, Actor actor) {
        if (in.reason() == null || in.reason().isBlank()) {
            throw ApiException.badRequest("reason_required", "Say why this changes, for the compliance officer", "reason");
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("name", in.name().trim());
        payload.put("summary", in.summary() == null ? null : in.summary().trim());
        payload.put("category", in.category());
        payload.put("businessClass", in.businessClass());
        payload.put("claimNoticeDays", in.claimNoticeDays() == null ? p.getClaimNoticeDays() : in.claimNoticeDays());
        payload.put("paymentFrequencies", in.paymentFrequencies());
        payload.put("graceDays", in.graceDays() == null ? p.getGraceDays() : in.graceDays());
        payload.put("pauseDays", in.pauseDays() == null ? p.getPauseDays() : in.pauseDays());
        payload.put("cancelAfterDays", in.cancelAfterDays() == null ? p.getCancelAfterDays() : in.cancelAfterDays());
        payload.put("claimTypes", in.claimTypes() == null ? p.getClaimTypes() : Products.cleanClaimTypes(in.claimTypes()));
        ConfigChanges.Change change = changes.propose(KIND, p.getId(), payload, in.activeFrom(), actor.id());
        ApprovalRequest request = approvals.request(actor, ACTION, "config_version", change.id(), null, in.reason().trim());
        changes.attachApproval(change.id(), request.id());
        audit.record(actor, "product_change_proposed", "products", p.getId(), Map.of("version", change.version()));
    }

    Optional<PendingChange> pending(UUID productId) {
        return changes.open(KIND, productId).map(c -> new PendingChange(c.id(), c.version(), c.status(), c.activeFrom(),
                c.createdAt(), c.payload()));
    }

    // ---- approval handler ----

    @Override
    public String action() {
        return ACTION;
    }

    @Override
    public Set<String> approverRoles() {
        return Set.of(Roles.COMPLIANCE_OFFICER);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "Changes what clients read and sign";
    }

    @Override
    public String title(ApprovalRequest request) {
        return changes.find(request.entityId())
                .flatMap(c -> products.findById(c.entityId()).map(p -> "Change " + p.getName() + " (version " + c.version() + ")"
                        + (c.activeFrom() == null ? "" : ", from " + c.activeFrom().toLocalDate())))
                .orElse("Change a product");
    }

    @Override
    public String detail(ApprovalRequest request) {
        return changes.find(request.entityId()).flatMap(c -> products.findById(c.entityId()).map(p -> {
            ProductInput next = input(c.payload());
            List<String> parts = new java.util.ArrayList<>();
            diff(parts, "Name", p.getName(), next.name());
            diff(parts, "Line for lists", p.getSummary(), next.summary());
            diff(parts, "Category", p.getCategory(), next.category());
            diff(parts, "Business", p.getBusinessClass(), next.businessClass());
            diff(parts, "Days to report a claim", String.valueOf(p.getClaimNoticeDays()), String.valueOf(next.claimNoticeDays()));
            String before = String.join(", ", p.getPaymentFrequencies().stream().map(m -> String.valueOf(m.get("frequency"))).toList());
            diff(parts, "Payment", before, String.join(", ", next.paymentFrequencies()));
            diff(parts, "Grace days", String.valueOf(p.getGraceDays()), String.valueOf(next.graceDays()));
            diff(parts, "Days before pausing ends", String.valueOf(p.getPauseDays()), String.valueOf(next.pauseDays()));
            diff(parts, "Days before cancelling", String.valueOf(p.getCancelAfterDays()), String.valueOf(next.cancelAfterDays()));
            diff(parts, "Claim types", claimSummary(p.getClaimTypes()), claimSummary(next.claimTypes()));
            return parts.isEmpty() ? "No visible change" : String.join(" · ", parts);
        })).orElse(null);
    }

    /** "Someone was hurt (3 documents), Property damaged (2 documents)": what the person approving needs to compare. */
    @SuppressWarnings("unchecked")
    private static String claimSummary(List<Map<String, Object>> types) {
        if (types == null) {
            return "";
        }
        return types.stream().map(t -> t.get("label") + " (" + (t.get("checklist") instanceof List<?> l ? l.size() : 0) + " documents"
                + (Boolean.TRUE.equals(t.get("health")) ? ", health" : "") + ")").collect(java.util.stream.Collectors.joining(", "));
    }

    private static void diff(List<String> parts, String label, String before, String after) {
        if (!java.util.Objects.equals(before == null ? "" : before, after == null ? "" : after)) {
            parts.add(label + ": " + (before == null || before.isBlank() ? "(none)" : before) + " → " + (after == null || after.isBlank() ? "(none)" : after));
        }
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        ConfigChanges.Change c = changes.approve(request.entityId());
        if (c.activeFrom() == null || !c.activeFrom().isAfter(OffsetDateTime.now())) {
            publish(c, approver);
        }
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        changes.reject(request.entityId());
    }

    /** Approved changes whose date has come; called by the publishing job. */
    @Transactional
    public int publishDue() {
        List<ConfigChanges.Change> due = changes.due().stream().filter(c -> KIND.equals(c.kind())).toList();
        due.forEach(c -> InsurerContext.callAs(c.insurerId(), () -> {
            publish(c, Actor.SYSTEM);
            return null;
        }));
        return due.size();
    }

    private void publish(ConfigChanges.Change c, Actor actor) {
        productService.applyApproved(c.entityId(), c.payload());
        changes.markPublished(c.id());
        audit.record(actor, "product_change_published", "products", c.entityId(), Map.of("version", c.version()));
    }

    @SuppressWarnings("unchecked")
    static ProductInput input(Map<String, Object> m) {
        return new ProductInput(null, (String) m.get("name"), (String) m.get("summary"), (String) m.get("category"),
                (String) m.get("businessClass"), m.get("claimNoticeDays") == null ? null : ((Number) m.get("claimNoticeDays")).intValue(),
                (List<String>) m.get("paymentFrequencies"), null, null, integer(m.get("graceDays")), integer(m.get("pauseDays")),
                integer(m.get("cancelAfterDays")), (List<Map<String, Object>>) m.get("claimTypes"));
    }

    private static Integer integer(Object o) {
        return o instanceof Number n ? n.intValue() : null;
    }
}
