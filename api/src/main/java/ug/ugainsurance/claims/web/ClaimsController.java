package ug.ugainsurance.claims.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import ug.ugainsurance.claims.ClaimViews.ClientClaim;
import ug.ugainsurance.claims.ClaimViews.ClientRow;
import ug.ugainsurance.claims.ClaimViews.Guide;
import ug.ugainsurance.claims.ClaimViews.MessageInput;
import ug.ugainsurance.claims.ClaimViews.ReplyInput;
import ug.ugainsurance.claims.ClaimViews.ReportInput;
import ug.ugainsurance.claims.ClientClaims;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Claims: GET /v1/policies/{id}/claim-guide, POST /v1/claims, GET /v1/claims, GET
 * /v1/claims/{id}, POST /v1/claims/{id}/files, POST /v1/claims/{id}/documents-sent and more.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to ClientClaims, and returns what it gives back. Every rule, role check and state
 * change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Claims")
class ClaimsController {

    private final ClientClaims claims;
    private final CurrentActor actor;

    ClaimsController(ClientClaims claims, CurrentActor actor) {
        this.claims = claims;
        this.actor = actor;
    }

    @GetMapping("/v1/policies/{id}/claim-guide")
    @Operation(summary = "Deadline and checklist before reporting; the days left count from the incident date (FR-C-02)")
    Guide guide(@PathVariable UUID id, @RequestParam(required = false) LocalDate incidentDate) {
        return claims.guide(client(), id, incidentDate);
    }

    @PostMapping("/v1/claims")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Report a claim; send an Idempotency-Key and the phone's draft ID so a retry makes no second claim (FR-C-01)")
    ClientClaim report(@RequestBody ReportInput in) {
        return claims.report(client(), in);
    }

    @GetMapping("/v1/claims")
    @Operation(summary = "The client's claims and their stage (FR-C-04)")
    List<ClientRow> mine() {
        return claims.mine(client());
    }

    @GetMapping("/v1/claims/{id}")
    ClientClaim get(@PathVariable UUID id) {
        return claims.get(client(), id);
    }

    @PostMapping(path = "/v1/claims/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a photo or document; damage photos carry time and GPS (FR-C-03)")
    ClientClaim upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
                       @RequestParam(required = false) String kind, @RequestParam(required = false) String requirementKey,
                       @RequestParam(required = false) OffsetDateTime takenAt, @RequestParam(required = false) Double lat,
                       @RequestParam(required = false) Double lng) throws IOException {
        return claims.upload(client(), id, kind, requirementKey, file.getBytes(), takenAt, lat, lng);
    }

    @PostMapping("/v1/claims/{id}/documents-sent")
    @Operation(summary = "Say the documents asked for are added; the clock starts again (FR-C-10)")
    ClientClaim reply(@PathVariable UUID id, @RequestBody ReplyInput in) {
        return claims.reply(client(), id, in == null ? null : in.note());
    }

    @PostMapping("/v1/claims/{id}/messages")
    @Operation(summary = "Write to the claims officer (FR-C-06)")
    ClientClaim message(@PathVariable UUID id, @RequestBody MessageInput in) {
        return claims.message(client(), id, in == null ? null : in.body());
    }

    @PostMapping("/v1/claims/{id}/review")
    @Operation(summary = "Ask for a declined claim to be looked at again by another officer, within 30 days (FR-C-12)")
    ClientClaim review(@PathVariable UUID id, @RequestBody ReviewInput in) {
        return claims.requestReview(client(), id, in == null ? null : in.why());
    }

    record ReviewInput(String why) {
    }

    private UUID client() {
        return actor.require().id();
    }
}
