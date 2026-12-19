package ug.ugainsurance.content.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.content.ContentAuthoring;
import ug.ugainsurance.content.ContentViews.CardInput;
import ug.ugainsurance.content.ContentViews.ProductInput;
import ug.ugainsurance.content.ContentViews.ProductRow;
import ug.ugainsurance.content.ContentViews.VersionMeta;
import ug.ugainsurance.content.ContentViews.VersionView;
import ug.ugainsurance.content.Products;
import ug.ugainsurance.shared.security.CurrentActor;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Products and the content workflow for staff (SDD 3.4.2; Figma 103, 47, 15). */
@RestController
@RequestMapping("/v1/staff")
@Tag(name = "Content (staff)")
class StaffContentController {

    record NewDraft(String language) {
    }

    record Resolve(String resolution, String note) {
    }

    record Note(String note) {
    }

    record Approve(OffsetDateTime publishAt) {
    }

    private final Products products;
    private final ContentAuthoring authoring;
    private final CurrentActor actor;

    StaffContentController(Products products, ContentAuthoring authoring, CurrentActor actor) {
        this.products = products;
        this.authoring = authoring;
        this.actor = actor;
    }

    @GetMapping("/products")
    @Operation(summary = "Products with their live and open versions")
    List<ProductRow> products() {
        return products.list();
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a product (administrator or content editor)")
    ProductRow addProduct(@RequestBody ProductInput body) {
        return products.create(actor.require(), body);
    }

    @PutMapping("/products/{id}")
    @Operation(summary = "Change a product's name, category and payment options")
    ProductRow updateProduct(@PathVariable UUID id, @RequestBody ProductInput body) {
        return products.update(actor.require(), id, body);
    }

    @PostMapping("/products/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Start a new draft, copied from the newest version (content editor)")
    VersionView newDraft(@PathVariable UUID id, @RequestBody(required = false) NewDraft body) {
        return authoring.newDraft(actor.require(), id, body == null ? null : body.language());
    }

    @GetMapping("/versions")
    @Operation(summary = "Versions waiting for review (status=in_review)")
    List<VersionView> versions(@RequestParam(defaultValue = "in_review") String status) {
        return authoring.inReview();
    }

    @GetMapping("/versions/{id}")
    @Operation(summary = "A version with its cards, checks, conflict flags and checklist")
    VersionView version(@PathVariable UUID id) {
        return authoring.get(id);
    }

    @PutMapping("/versions/{id}")
    @Operation(summary = "Change a draft's title, full wording and three points to remember")
    VersionView updateMeta(@PathVariable UUID id, @RequestBody VersionMeta body) {
        return authoring.updateMeta(actor.require(), id, body);
    }

    @PutMapping("/versions/{id}/cards")
    @Operation(summary = "Replace every card of a draft, in order (60 words or fewer each)")
    VersionView cards(@PathVariable UUID id, @RequestBody List<CardInput> body) {
        return authoring.replaceCards(actor.require(), id, body);
    }

    @PostMapping("/versions/{id}/submit")
    @Operation(summary = "Send a draft for review; conflict flags are found now")
    VersionView submit(@PathVariable UUID id) {
        return authoring.submit(actor.require(), id);
    }

    @PostMapping("/versions/{id}/flags/{flagId}/resolve")
    @Operation(summary = "Resolve a conflict flag: keep_covered or keep_not_covered (compliance)")
    VersionView resolve(@PathVariable UUID id, @PathVariable UUID flagId, @RequestBody Resolve body) {
        return authoring.resolveFlag(actor.require(), id, flagId, body.resolution(), body.note());
    }

    record Reviewed(boolean done) {
    }

    @PostMapping("/versions/{id}/plain-language-review")
    @Operation(summary = "Confirm the cards read plainly (NFR-U-01; compliance, not the writer)")
    VersionView plainLanguage(@PathVariable UUID id, @RequestBody Reviewed body) {
        return authoring.plainLanguageReviewed(actor.require(), id, body.done());
    }

    @PostMapping("/versions/{id}/send-back")
    @Operation(summary = "Return a version to the editor with a note (compliance)")
    VersionView sendBack(@PathVariable UUID id, @RequestBody Note body) {
        return authoring.sendBack(actor.require(), id, body.note());
    }

    @PostMapping("/versions/{id}/approve")
    @Operation(summary = "Approve and publish now, or at publishAt (compliance; not your own work)")
    VersionView approve(@PathVariable UUID id, @RequestBody(required = false) Approve body) {
        return authoring.approve(actor.require(), id, body == null ? null : body.publishAt());
    }
}
