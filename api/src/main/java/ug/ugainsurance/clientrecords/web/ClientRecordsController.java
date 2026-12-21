package ug.ugainsurance.clientrecords.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.accounts.ClientDirectory.Found;
import ug.ugainsurance.clientrecords.ClientRecords;
import ug.ugainsurance.clientrecords.ClientRecords.Record;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of the client record (staff): GET /v1/staff/clients?q=, POST /v1/staff/clients/{id}/open and POST
 * /v1/staff/clients/{id}/full-id.
 *
 * <p>Thin on purpose: it hands the request to ClientRecords, which writes the reason to the log before it
 * returns anything. Opening is a POST because it records that someone looked.
 */
@RestController
@Tag(name = "Client records (staff)")
class ClientRecordsController {

    record ReasonInput(String reason) {
    }

    private final ClientRecords records;
    private final CurrentActor actor;

    ClientRecordsController(ClientRecords records, CurrentActor actor) {
        this.records = records;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/clients")
    @Operation(summary = "Find a client by name or phone; the phone is masked and no reason is needed (FR-S-12)")
    List<Found> search(@RequestParam(defaultValue = "") String q) {
        return records.search(actor.require(), q);
    }

    @PostMapping("/v1/staff/clients/{id}/open")
    @Operation(summary = "Open a client's record with a reason, which is logged (FR-S-12)")
    Record open(@PathVariable UUID id, @RequestBody ReasonInput in) {
        return records.open(actor.require(), id, in == null ? null : in.reason());
    }

    @PostMapping("/v1/staff/clients/{id}/full-id")
    @Operation(summary = "Show the whole National ID number for a further reason, which is logged (FR-S-12)")
    Map<String, String> fullId(@PathVariable UUID id, @RequestBody ReasonInput in) {
        return Map.of("nationalId", records.fullNationalId(actor.require(), id, in == null ? null : in.reason()));
    }
}
