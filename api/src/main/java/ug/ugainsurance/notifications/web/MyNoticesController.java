package ug.ugainsurance.notifications.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.CurrentActor;

@RestController
@Tag(name = "Notifications")
class MyNoticesController {

    private final Notices notices;
    private final CurrentActor actor;

    MyNoticesController(Notices notices, CurrentActor actor) {
        this.notices = notices;
        this.actor = actor;
    }

    @GetMapping("/v1/me/notifications")
    @Operation(summary = "In-app messages, newest first (FR-P-11)")
    List<Notices.InApp> mine() {
        return notices.inApp(actor.require().id());
    }
}
