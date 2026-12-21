package ug.ugainsurance.datarequests.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.datarequests.DataRequests;
import ug.ugainsurance.datarequests.DataRequests.ClientView;
import ug.ugainsurance.datarequests.DataRequests.Detail;
import ug.ugainsurance.datarequests.DataRequests.Row;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * HTTP face of data requests. Client: POST and GET /v1/data-requests. Staff: GET /v1/staff/data-requests and
 * /{id}, POST .../verify-identity, .../correct-profile, .../route, .../complete, .../reject and .../resend-link.
 * Public, signed: GET /v1/data-copies/{id}?expires=&amp;sig=, the link sent by SMS.
 *
 * <p>Thin on purpose: every rule, role check and date lives in DataRequests (SDD 2.2).
 */
@RestController
@Tag(name = "Data requests")
class DataRequestsController {

    record MakeInput(String type, String details, Boolean aboutHealth) {
    }

    record NoteInput(String note) {
    }

    record ReasonInput(String reason) {
    }

    record RouteInput(UUID staffId) {
    }

    record ProfileInput(String firstName, String middleName, String surname, String language) {
    }

    private final DataRequests requests;
    private final CurrentActor actor;

    DataRequestsController(DataRequests requests, CurrentActor actor) {
        this.requests = requests;
        this.actor = actor;
    }

    @PostMapping("/v1/data-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ask for a copy, a correction or a deletion of your data (FR-A-05)")
    ClientView make(@RequestBody MakeInput in) {
        return requests.make(actor.require().id(), in == null ? null : in.type(), in == null ? null : in.details(),
                in != null && Boolean.TRUE.equals(in.aboutHealth()));
    }

    @GetMapping("/v1/data-requests")
    List<ClientView> mine() {
        return requests.mine(actor.require().id());
    }

    @GetMapping("/v1/data-copies/{id}")
    @Operation(summary = "Download a data copy through the signed link sent by SMS (FR-S-13)")
    ResponseEntity<byte[]> download(@PathVariable UUID id, @RequestParam long expires, @RequestParam String sig) {
        DataRequests.Copy c = requests.download(id, expires, sig);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "attachment; filename=\"" + c.fileName() + "\"").body(c.bytes());
    }

    @GetMapping("/v1/staff/data-requests")
    List<Row> queue(@RequestParam(defaultValue = "open") String view) {
        return requests.queue(actor.require(), view);
    }

    @GetMapping("/v1/staff/data-requests/health-officers")
    @Operation(summary = "Who a health correction can be routed to")
    List<StaffDirectory.Person> healthOfficers() {
        return requests.healthOfficers(actor.require());
    }

    @GetMapping("/v1/staff/data-requests/{id}")
    Detail get(@PathVariable UUID id) {
        return requests.get(actor.require(), id);
    }

    @PostMapping("/v1/staff/data-requests/{id}/verify-identity")
    Detail verify(@PathVariable UUID id) {
        return requests.verifyIdentity(actor.require(), id);
    }

    @PostMapping("/v1/staff/data-requests/{id}/correct-profile")
    Detail correct(@PathVariable UUID id, @RequestBody ProfileInput in) {
        return requests.correctProfile(actor.require(), id, in.firstName(), in.middleName(), in.surname(), in.language());
    }

    @PostMapping("/v1/staff/data-requests/{id}/route")
    @Operation(summary = "Send a health correction to an officer with the health-data permission (FR-S-13)")
    Detail route(@PathVariable UUID id, @RequestBody RouteInput in) {
        return requests.route(actor.require(), id, in == null ? null : in.staffId());
    }

    @PostMapping("/v1/staff/data-requests/{id}/complete")
    @Operation(summary = "Carry the request out and send the letter")
    Detail complete(@PathVariable UUID id, @RequestBody(required = false) NoteInput in) {
        return requests.complete(actor.require(), id, in == null ? null : in.note());
    }

    @PostMapping("/v1/staff/data-requests/{id}/reject")
    Detail reject(@PathVariable UUID id, @RequestBody ReasonInput in) {
        return requests.reject(actor.require(), id, in == null ? null : in.reason());
    }

    @PostMapping("/v1/staff/data-requests/{id}/resend-link")
    Detail resend(@PathVariable UUID id) {
        return requests.resendLink(actor.require(), id);
    }
}
