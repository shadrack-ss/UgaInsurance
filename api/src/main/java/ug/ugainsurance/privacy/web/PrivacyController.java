package ug.ugainsurance.privacy.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.privacy.Consents;
import ug.ugainsurance.shared.security.CurrentActor;

@RestController
@Tag(name = "Privacy")
class PrivacyController {

    private final Consents consents;
    private final CurrentActor actor;

    PrivacyController(Consents consents, CurrentActor actor) {
        this.consents = consents;
        this.actor = actor;
    }

    @GetMapping("/v1/privacy/notice")
    @Operation(summary = "The insurer's current privacy notice version (shown before sign-up)")
    Consents.Notice notice() {
        return consents.currentNotice();
    }

    @PostMapping("/v1/me/consents")
    @Operation(summary = "Agree to the current notice and set the optional consents (FR-A-04, FR-A-09)")
    Consents.Status record(@RequestBody Consents.Choices choices) {
        return consents.record(actor.require().id(), choices);
    }
}
