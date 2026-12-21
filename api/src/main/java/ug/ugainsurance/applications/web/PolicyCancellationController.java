package ug.ugainsurance.applications.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.applications.PolicyCancellation;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Policies behind on payment (staff): GET /v1/staff/policies/behind, POST
 * /v1/staff/policies/{id}/cancel.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (staff token, checked by SecurityConfig)
 * who is calling, hands over to PolicyCancellation, and returns what it gives back. Every rule, role check and
 * state change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Policies behind on payment (staff)")
class PolicyCancellationController {

    record CancelInput(String reason) {
    }

    private final PolicyCancellation cancellation;
    private final CurrentActor actor;

    PolicyCancellationController(PolicyCancellation cancellation, CurrentActor actor) {
        this.cancellation = cancellation;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/policies/behind")
    @Operation(summary = "Policies in grace or paused after a missed instalment (FR-M-06)")
    List<PolicyCancellation.Behind> behind() {
        return cancellation.behind(actor.require());
    }

    @GetMapping("/v1/staff/policies")
    @Operation(summary = "Policies in one state, such as active or grace_period (FR-S-15)")
    List<PolicyCancellation.InState> inState(@org.springframework.web.bind.annotation.RequestParam String status) {
        return cancellation.inState(actor.require(), status);
    }

    @PostMapping("/v1/staff/policies/{id}/cancel")
    @Operation(summary = "Ask to cancel a policy behind on payment; a second person must agree in Approvals (FR-M-06)")
    void cancel(@PathVariable UUID id, @RequestBody CancelInput in) {
        cancellation.request(actor.require(), id, in == null ? null : in.reason());
    }
}
