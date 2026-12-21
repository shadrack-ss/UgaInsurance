package ug.ugainsurance.staff.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.staff.AuditSearch;

/**
 * HTTP face of the audit log (staff): GET /v1/staff/audit and POST /v1/staff/audit/verify.
 *
 * <p>Thin on purpose: AuditSearch checks the role and builds the page (SDD 2.2).
 */
@RestController
@Tag(name = "Audit log (staff)")
class AuditController {

    private final AuditSearch search;
    private final CurrentActor actor;

    AuditController(AuditSearch search, CurrentActor actor) {
        this.search = search;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/audit")
    @Operation(summary = "Search the audit log, newest first, 50 at a time (FR-S-06)")
    AuditSearch.Page find(@RequestParam(required = false) String action, @RequestParam(required = false) String entity,
                          @RequestParam(required = false) UUID actorId, @RequestParam(required = false) UUID entityId,
                          @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
                          @RequestParam(required = false) Long before) {
        return search.search(actor.require(), action, entity, actorId, entityId, from, to, before);
    }

    @PostMapping("/v1/staff/audit/verify")
    @Operation(summary = "Check that no row of the audit chain was changed")
    AuditSearch.Chain verify() {
        return search.verify(actor.require());
    }
}
