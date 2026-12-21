package ug.ugainsurance.staff.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.Approvals;
import ug.ugainsurance.staff.StaffDirectory;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * HTTP face of Approvals: POST /v1/staff/approvals/{id}/approve, POST /v1/staff/approvals/{id}/reject.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (staff token, checked by SecurityConfig)
 * who is calling, hands over to Approvals / StaffDirectory, and returns what it gives back. Every rule, role
 * check and state change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@RequestMapping("/v1/staff/approvals")
@Tag(name = "Approvals")
class ApprovalsController {

    record Person(String name, String role) {
    }

    record Row(UUID id, String action, String title, String detail, String reason, String why, Person askedBy, OffsetDateTime requestedAt,
               Long amountUgx, String status, Person decidedBy, String decisionReason, OffsetDateTime decidedAt) {
    }

    record Decision(String reason) {
    }

    private final Approvals approvals;
    private final StaffDirectory directory;
    private final CurrentActor actor;

    ApprovalsController(Approvals approvals, StaffDirectory directory, CurrentActor actor) {
        this.approvals = approvals;
        this.directory = directory;
        this.actor = actor;
    }

    /** view: waiting (for me to decide), mine (I asked) or decided (last 30 days). */
    @GetMapping
    @Operation(summary = "Requests that need a second person (Figma 101)")
    List<Row> list(@RequestParam(defaultValue = "waiting") String view) {
        List<ApprovalRequest> rows = switch (view) {
            case "mine" -> approvals.askedBy(actor.require());
            case "decided" -> approvals.decidedSince(actor.require(), OffsetDateTime.now().minusDays(30));
            default -> approvals.waitingFor(actor.require());
        };
        Set<UUID> ids = new HashSet<>();
        rows.forEach(r -> {
            ids.add(r.requestedBy());
            if (r.decidedBy() != null) ids.add(r.decidedBy());
        });
        Map<UUID, StaffDirectory.Person> people = directory.findAll(ids);
        return rows.stream().map(r -> new Row(r.id(), r.action(), approvals.title(r), approvals.detail(r), r.requestReason(),
                approvals.whyItNeedsASecondPerson(r.action()), person(people.get(r.requestedBy())), r.requestedAt(),
                r.amountUgx(), r.status(), person(people.get(r.decidedBy())), r.decisionReason(), r.decidedAt())).toList();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Agree to a request (not your own, within your role and limit)")
    ApprovalRequest approve(@PathVariable UUID id, @RequestBody(required = false) Decision body) {
        return approvals.approve(id, actor.require(), body == null ? null : body.reason());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Refuse a request, with the reason the requester will see")
    ApprovalRequest reject(@PathVariable UUID id, @RequestBody Decision body) {
        return approvals.reject(id, actor.require(), body.reason());
    }

    private static Person person(StaffDirectory.Person p) {
        return p == null ? null : new Person(p.name(), p.role());
    }
}
