package ug.ugainsurance.applications.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.applications.ApplicationViews.DeclineInput;
import ug.ugainsurance.applications.ApplicationViews.InfoInput;
import ug.ugainsurance.applications.ApplicationViews.QueueRow;
import ug.ugainsurance.applications.ApplicationViews.QuoteInput;
import ug.ugainsurance.applications.ApplicationViews.StaffApplication;
import ug.ugainsurance.applications.Underwriting;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Underwriting (staff): GET /v1/staff/applications, GET /v1/staff/applications/{id}, POST
 * /v1/staff/applications/{id}/take, POST /v1/staff/applications/{id}/request-info, POST
 * /v1/staff/applications/{id}/quote, POST /v1/staff/applications/{id}/decline.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (staff token, checked by SecurityConfig)
 * who is calling, hands over to Underwriting, and returns what it gives back. Every rule, role check and state
 * change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Underwriting (staff)")
class UnderwritingController {

    private final Underwriting underwriting;
    private final CurrentActor actor;

    UnderwritingController(Underwriting underwriting, CurrentActor actor) {
        this.underwriting = underwriting;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/applications")
    @Operation(summary = "The underwriting queue, oldest first (FR-S-01)")
    List<QueueRow> queue(@RequestParam(defaultValue = "open") String view) {
        return underwriting.queue(actor.require(), view);
    }

    @GetMapping("/v1/staff/applications/{id}")
    StaffApplication get(@PathVariable UUID id) {
        return underwriting.get(actor.require(), id);
    }

    @PostMapping("/v1/staff/applications/{id}/take")
    StaffApplication take(@PathVariable UUID id) {
        return underwriting.take(actor.require(), id);
    }

    @PostMapping("/v1/staff/applications/{id}/request-info")
    @Operation(summary = "Ask the client for more; the waiting clock pauses (FR-P-12)")
    StaffApplication requestInfo(@PathVariable UUID id, @RequestBody InfoInput in) {
        return underwriting.requestInfo(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/applications/{id}/quote")
    @Operation(summary = "Issue a quote (FR-P-04); a later quote replaces an unsigned one")
    StaffApplication quote(@PathVariable UUID id, @RequestBody QuoteInput in) {
        return underwriting.quote(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/applications/{id}/decline")
    @Operation(summary = "Propose a decline; a second underwriter must agree before the client is told (FR-P-13)")
    StaffApplication decline(@PathVariable UUID id, @RequestBody DeclineInput in) {
        return underwriting.proposeDecline(actor.require(), id, in);
    }
}
