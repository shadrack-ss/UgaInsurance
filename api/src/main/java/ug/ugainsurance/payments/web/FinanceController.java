package ug.ugainsurance.payments.web;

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
import ug.ugainsurance.payments.FinanceDesk;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of the finance view (staff): GET /v1/staff/finance/summary, /failed and /unmatched, and POST
 * /v1/staff/finance/unmatched/{id}/match and /refund-due (FR-S-16).
 *
 * <p>Thin on purpose: FinanceDesk checks the role and every rule (SDD 2.2).
 */
@RestController
@Tag(name = "Finance (staff)")
class FinanceController {

    record MatchInput(UUID policyId) {
    }

    record NoteInput(String note) {
    }

    private final FinanceDesk finance;
    private final CurrentActor actor;

    FinanceController(FinanceDesk finance, CurrentActor actor) {
        this.finance = finance;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/finance/summary")
    FinanceDesk.Summary summary() {
        return finance.summary(actor.require());
    }

    @GetMapping("/v1/staff/finance/failed")
    @Operation(summary = "Failed and timed-out payments of the last 30 days")
    List<FinanceDesk.Failed> failed() {
        return finance.failed(actor.require());
    }

    @GetMapping("/v1/staff/finance/unmatched")
    @Operation(summary = "Money that matched no payment")
    List<FinanceDesk.Unmatched> unmatched(@RequestParam(defaultValue = "true") boolean open) {
        return finance.unmatched(actor.require(), open);
    }

    @PostMapping("/v1/staff/finance/unmatched/{id}/match")
    @Operation(summary = "Match the money to a policy; it settles as a normal payment")
    FinanceDesk.Unmatched match(@PathVariable UUID id, @RequestBody MatchInput in) {
        return finance.match(actor.require(), id, in == null ? null : in.policyId());
    }

    @PostMapping("/v1/staff/finance/unmatched/{id}/refund-due")
    @Operation(summary = "Mark the money to be paid back")
    FinanceDesk.Unmatched refund(@PathVariable UUID id, @RequestBody NoteInput in) {
        return finance.refer(actor.require(), id, in == null ? null : in.note());
    }
}
