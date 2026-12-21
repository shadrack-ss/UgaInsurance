package ug.ugainsurance.accounts.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.accounts.domain.Client;
import ug.ugainsurance.accounts.infrastructure.ClientRepository;
import ug.ugainsurance.privacy.Consents;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Client sign-in: GET /v1/me.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to ClientRepository / Consents, and returns what it gives back. Every rule, role
 * check and state change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Client sign-in")
class MeController {

    record Me(String id, String phone, String firstName, String middleName, String surname, String language,
              Consents.Status privacy) {
    }

    private final ClientRepository clients;
    private final Consents consents;
    private final CurrentActor actor;

    MeController(ClientRepository clients, Consents consents, CurrentActor actor) {
        this.clients = clients;
        this.consents = consents;
        this.actor = actor;
    }

    /** privacy.needsReconsent = show what changed and ask again before continuing (FR-A-09). */
    @GetMapping("/v1/me")
    @Operation(summary = "The signed-in client, with where they stand on the privacy notice")
    @Transactional(readOnly = true)
    Me me() {
        Client c = clients.findById(actor.require().id()).orElseThrow();
        return new Me(c.getId().toString(), c.getPhone(), c.getFirstName(), c.getMiddleName(), c.getSurname(),
                c.getLanguage(), consents.status(c.getId()));
    }
}
