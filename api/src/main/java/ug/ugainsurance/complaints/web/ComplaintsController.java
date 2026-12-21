package ug.ugainsurance.complaints.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.complaints.Complaints;
import ug.ugainsurance.complaints.Complaints.ClientView;
import ug.ugainsurance.complaints.Complaints.Detail;
import ug.ugainsurance.complaints.Complaints.Row;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of complaints. Client: POST /v1/complaints, GET /v1/complaints, GET /v1/complaints/{id}. Staff:
 * GET /v1/staff/complaints, GET /v1/staff/complaints/{id}, POST .../respond, .../escalate and .../close.
 *
 * <p>Thin on purpose: every rule, role check and date lives in Complaints (SDD 2.2).
 */
@RestController
@Tag(name = "Complaints")
class ComplaintsController {

    record MakeInput(String body, UUID claimId) {
    }

    record ResponseInput(String response) {
    }

    record EscalateInput(String to) {
    }

    private final Complaints complaints;
    private final CurrentActor actor;

    ComplaintsController(Complaints complaints, CurrentActor actor) {
        this.complaints = complaints;
        this.actor = actor;
    }

    @PostMapping("/v1/complaints")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Make a complaint; it gets a reply-by date (FR-S-14)")
    ClientView make(@RequestBody MakeInput in) {
        return complaints.make(actor.require().id(), in == null ? null : in.body(), in == null ? null : in.claimId());
    }

    @GetMapping("/v1/complaints")
    List<ClientView> mine() {
        return complaints.mine(actor.require().id());
    }

    @GetMapping("/v1/complaints/{id}")
    ClientView one(@PathVariable UUID id) {
        return complaints.mine(actor.require().id(), id);
    }

    @GetMapping("/v1/staff/complaints")
    @Operation(summary = "The complaints queue, soonest reply-by first")
    List<Row> queue(@RequestParam(defaultValue = "open") String view) {
        return complaints.queue(actor.require(), view);
    }

    @GetMapping("/v1/staff/complaints/{id}")
    Detail get(@PathVariable UUID id) {
        return complaints.get(actor.require(), id);
    }

    @PostMapping("/v1/staff/complaints/{id}/respond")
    @Operation(summary = "Write the reply the client reads")
    Detail respond(@PathVariable UUID id, @RequestBody ResponseInput in) {
        return complaints.respond(actor.require(), id, in == null ? null : in.response());
    }

    @PostMapping("/v1/staff/complaints/{id}/escalate")
    @Operation(summary = "Send it to the principal officer")
    Detail escalate(@PathVariable UUID id, @RequestBody EscalateInput in) {
        return complaints.escalate(actor.require(), id, in == null ? null : in.to());
    }

    @PostMapping("/v1/staff/complaints/{id}/close")
    Detail close(@PathVariable UUID id) {
        return complaints.close(actor.require(), id);
    }
}
