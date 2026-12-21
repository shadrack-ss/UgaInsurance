package ug.ugainsurance.staff.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.SignInSettings;
import ug.ugainsurance.staff.StaffAdmin;
import ug.ugainsurance.staff.StaffAdmin.Member;

/**
 * HTTP face of the team screen (staff): GET /v1/staff/team, GET and POST /v1/staff/sign-in-settings, and POST .../role, .../limit and .../health on one person.
 * Each POST only asks; a second administrator agrees on the Approvals screen (FR-S-11).
 *
 * <p>Thin on purpose: StaffAdmin checks the role and the ceiling and files the request (SDD 2.2).
 */
@RestController
@Tag(name = "Team (staff)")
class TeamController {

    record RoleInput(String role, String reason) {
    }

    record LimitInput(Long limitUgx, String reason) {
    }

    record HealthInput(Boolean grant, String reason) {
    }

    private final StaffAdmin team;
    private final SignInSettings signIn;
    private final CurrentActor actor;

    TeamController(StaffAdmin team, SignInSettings signIn, CurrentActor actor) {
        this.team = team;
        this.signIn = signIn;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/sign-in-settings")
    @Operation(summary = "How staff sign in now, and any change waiting for a second administrator (FR-S-19)")
    SignInSettings.View signInSettings() {
        return signIn.current(actor.require());
    }

    @PostMapping("/v1/staff/sign-in-settings")
    @Operation(summary = "Ask to change how staff sign in; a second administrator must agree")
    ApprovalRequest changeSignIn(@RequestBody SignInSettings.Input in) {
        return signIn.request(actor.require(), in);
    }

    @GetMapping("/v1/staff/team")
    List<Member> list() {
        return team.team(actor.require());
    }

    @PostMapping("/v1/staff/team/{id}/role")
    @Operation(summary = "Ask to change someone's role; a second administrator must agree")
    ApprovalRequest role(@PathVariable UUID id, @RequestBody RoleInput in) {
        return team.requestRole(actor.require(), id, in.role(), in.reason());
    }

    @PostMapping("/v1/staff/team/{id}/limit")
    @Operation(summary = "Ask to change someone's approval limit, within the role's ceiling")
    ApprovalRequest limit(@PathVariable UUID id, @RequestBody LimitInput in) {
        return team.requestLimit(actor.require(), id, in.limitUgx(), in.reason());
    }

    @PostMapping("/v1/staff/team/{id}/health")
    @Operation(summary = "Ask to give or take away the health-data permission")
    ApprovalRequest health(@PathVariable UUID id, @RequestBody HealthInput in) {
        return team.requestHealth(actor.require(), id, Boolean.TRUE.equals(in.grant()), in.reason());
    }
}
