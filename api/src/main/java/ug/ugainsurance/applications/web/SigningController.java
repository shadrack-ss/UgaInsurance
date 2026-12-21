package ug.ugainsurance.applications.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.applications.ApplicationViews.Summary;
import ug.ugainsurance.applications.Signing;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Sign: GET /v1/applications/{id}/summary, POST /v1/applications/{id}/confirm, POST
 * /v1/applications/{id}/signing-code, POST /v1/applications/{id}/sign.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to Signing, and returns what it gives back. Every rule, role check and state
 * change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Sign")
class SigningController {

    record ConfirmInput(String frequency, Boolean accepted) {
    }

    record SignInput(String code) {
    }

    private final Signing signing;
    private final CurrentActor actor;

    SigningController(Signing signing, CurrentActor actor) {
        this.signing = signing;
        this.actor = actor;
    }

    @GetMapping("/v1/applications/{id}/summary")
    @Operation(summary = "The one-screen summary to confirm and sign (FR-P-05)")
    Summary summary(@PathVariable UUID id) {
        return signing.summary(client(), id);
    }

    @PostMapping("/v1/applications/{id}/confirm")
    @Operation(summary = "Accept the summary and choose how often to pay; stores the content version read (FR-P-05, FR-P-06)")
    Summary confirm(@PathVariable UUID id, @RequestBody ConfirmInput in) {
        return signing.confirm(client(), id, in == null ? null : in.frequency(), in == null ? null : in.accepted());
    }

    @PostMapping("/v1/applications/{id}/signing-code")
    @Operation(summary = "Send the signing code by SMS: 5 minutes, bound to this summary (FR-P-07)")
    Summary code(@PathVariable UUID id, @RequestHeader(value = "User-Agent", required = false) String device) {
        return signing.sendCode(client(), id, device);
    }

    @PostMapping("/v1/applications/{id}/sign")
    @Operation(summary = "Sign with the code; 3 wrong codes lock signing for 30 minutes (FR-P-06, FR-P-07)")
    Summary sign(@PathVariable UUID id, @RequestBody SignInput in,
                 @RequestHeader(value = "User-Agent", required = false) String device) {
        return signing.sign(client(), id, in == null ? null : in.code(), device);
    }

    private UUID client() {
        return actor.require().id();
    }
}
