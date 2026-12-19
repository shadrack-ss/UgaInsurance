package ug.ugainsurance.content.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.content.PublishedContent.CatalogueItem;
import ug.ugainsurance.content.PublishedContent.VersionContent;
import ug.ugainsurance.content.PublishedContent.Wording;

/** Published products and cards, open to anyone (FR-A-02, FR-L-01, FR-L-02, FR-L-06). */
@RestController
@Tag(name = "Learn")
class ClientContentController {

    private final PublishedContent content;
    private final ug.ugainsurance.content.Glossary glossary;

    ClientContentController(PublishedContent content, ug.ugainsurance.content.Glossary glossary) {
        this.content = content;
        this.glossary = glossary;
    }

    @GetMapping("/v1/products")
    @Operation(summary = "The insurer's products with published cards, by category (FR-L-01)")
    List<CatalogueItem> catalogue(@RequestParam(required = false) String lang,
                                  @RequestParam(required = false) String category) {
        return content.catalogue(lang, category);
    }

    @GetMapping("/v1/products/{id}")
    @Operation(summary = "One product and the version a client would open")
    CatalogueItem product(@PathVariable UUID id, @RequestParam(required = false) String lang) {
        return content.product(id, lang);
    }

    @GetMapping("/v1/products/{id}/content")
    @Operation(summary = "The published cards and checks, in the client's language or English (FR-L-02, NFR-L-01)")
    VersionContent productContent(@PathVariable UUID id, @RequestParam(required = false) String lang) {
        return content.productContent(id, lang);
    }

    @GetMapping("/v1/glossary")
    @Operation(summary = "Every insurance term explained in plain words (FR-L-08)")
    List<ug.ugainsurance.content.Glossary.Entry> glossary(@RequestParam(required = false) String lang) {
        return glossary.all(PublishedContent.language(lang));
    }

    @GetMapping("/v1/versions/{versionId}")
    @Operation(summary = "A version a client started, still readable after a newer one is published (SDD 3.2.1 v)")
    VersionContent version(@PathVariable UUID versionId) {
        return content.version(versionId);
    }

    @GetMapping("/v1/versions/{versionId}/wording")
    @Operation(summary = "The full policy wording behind the cards (FR-L-06)")
    Wording wording(@PathVariable UUID versionId) {
        return content.wording(versionId);
    }
}
