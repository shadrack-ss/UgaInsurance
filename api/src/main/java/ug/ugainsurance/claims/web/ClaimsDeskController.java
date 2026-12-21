package ug.ugainsurance.claims.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ug.ugainsurance.claims.ClaimViews.ApproveInput;
import ug.ugainsurance.claims.ClaimViews.DeclineInput;
import ug.ugainsurance.claims.ClaimViews.DelayInput;
import ug.ugainsurance.claims.ClaimViews.DocsRequestInput;
import ug.ugainsurance.claims.ClaimViews.FindingInput;
import ug.ugainsurance.claims.ClaimViews.MessageInput;
import ug.ugainsurance.claims.ClaimViews.PaidInput;
import ug.ugainsurance.claims.ClaimViews.QueueRow;
import ug.ugainsurance.claims.ClaimViews.StaffClaim;
import ug.ugainsurance.claims.ClaimsDesk;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Claims (staff): GET /v1/staff/claims, GET /v1/staff/claims/{id}, POST
 * /v1/staff/claims/{id}/take, POST /v1/staff/claims/{id}/request-documents, POST
 * /v1/staff/claims/{id}/findings, POST /v1/staff/claims/{id}/approve and more.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (staff token, checked by SecurityConfig)
 * who is calling, hands over to ClaimsDesk, and returns what it gives back. Every rule, role check and state
 * change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Claims (staff)")
class ClaimsDeskController {

    private final ClaimsDesk desk;
    private final CurrentActor actor;

    ClaimsDeskController(ClaimsDesk desk, CurrentActor actor) {
        this.desk = desk;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/claims")
    @Operation(summary = "The claims queue, oldest first (FR-S-02)")
    List<QueueRow> queue(@RequestParam(defaultValue = "open") String view) {
        return desk.queue(actor.require(), view);
    }

    @GetMapping("/v1/staff/claims/{id}")
    StaffClaim get(@PathVariable UUID id) {
        return desk.get(actor.require(), id);
    }

    @PostMapping("/v1/staff/claims/{id}/take")
    StaffClaim take(@PathVariable UUID id) {
        return desk.take(actor.require(), id);
    }

    @PostMapping("/v1/staff/claims/{id}/request-documents")
    @Operation(summary = "Ask the client for documents; the target clock stops (FR-C-10)")
    StaffClaim requestDocuments(@PathVariable UUID id, @RequestBody DocsRequestInput in) {
        return desk.requestDocuments(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/claims/{id}/findings")
    @Operation(summary = "Record what a loss adjuster, assessor or investigator found (FR-C-14)")
    StaffClaim finding(@PathVariable UUID id, @RequestBody FindingInput in) {
        return desk.addFinding(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/claims/{id}/approve")
    @Operation(summary = "Approve with the assessed loss and excess; above the officer's limit a claims manager must agree (FR-C-07, FR-C-11)")
    StaffClaim approve(@PathVariable UUID id, @RequestBody ApproveInput in) {
        return desk.approve(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/claims/{id}/decline")
    @Operation(summary = "Propose a decline citing the policy clause; a second officer must agree before the client is told (FR-C-05, FR-C-11)")
    StaffClaim decline(@PathVariable UUID id, @RequestBody DeclineInput in) {
        return desk.proposeDecline(actor.require(), id, in);
    }

    @PostMapping("/v1/staff/claims/{id}/delay-reason")
    @Operation(summary = "Write the reason a claim is taking longer than planned (FR-C-05)")
    StaffClaim delay(@PathVariable UUID id, @RequestBody DelayInput in) {
        return desk.writeDelayReason(actor.require(), id, in == null ? null : in.reason());
    }

    @PostMapping("/v1/staff/claims/{id}/mark-paid")
    @Operation(summary = "Record that the payout was made")
    StaffClaim paid(@PathVariable UUID id, @RequestBody PaidInput in) {
        return desk.markPaid(actor.require(), id, in == null ? null : in.reference());
    }

    @PostMapping("/v1/staff/claims/{id}/messages")
    @Operation(summary = "Write to the client (FR-C-06)")
    StaffClaim message(@PathVariable UUID id, @RequestBody MessageInput in) {
        return desk.message(actor.require(), id, in == null ? null : in.body());
    }

    @PostMapping(path = "/v1/staff/claims/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an adjuster's report or another document")
    StaffClaim upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
                      @RequestParam(required = false) String kind) throws IOException {
        return desk.upload(actor.require(), id, kind, file.getBytes());
    }
}
