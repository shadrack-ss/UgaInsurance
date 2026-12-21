package ug.ugainsurance.learn.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.learn.Reading;
import ug.ugainsurance.learn.ReadingAnalytics;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Learn: PUT /v1/reading/{versionId}, GET /v1/reading/{versionId}, GET /v1/reading, POST
 * /v1/reading/{versionId}/checks/{checkId}, POST /v1/reading/events.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to Reading / ReadingAnalytics, and returns what it gives back. Every rule, role
 * check and state change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Learn")
class ReadingController {

    record AnswerInput(Integer option) {
    }

    private final Reading reading;
    private final ReadingAnalytics analytics;
    private final CurrentActor actor;

    ReadingController(Reading reading, ReadingAnalytics analytics, CurrentActor actor) {
        this.reading = reading;
        this.analytics = analytics;
        this.actor = actor;
    }

    @PutMapping("/v1/reading/{versionId}")
    @Operation(summary = "Save cards viewed, the resume point and first answers; returns Read and Understood (FR-L-03, FR-L-04)")
    Reading.Progress save(@PathVariable UUID versionId, @RequestBody Reading.Save save) {
        return reading.save(actor.require().id(), versionId, save);
    }

    @GetMapping("/v1/reading/{versionId}")
    @Operation(summary = "The signed-in client's progress in one version")
    Reading.Progress progress(@PathVariable UUID versionId) {
        return reading.progress(actor.require().id(), versionId);
    }

    @GetMapping("/v1/reading")
    @Operation(summary = "Progress in several versions, for the catalogue's resume lines")
    List<Reading.Progress> progress(@RequestParam List<UUID> versionIds) {
        return reading.progress(actor.require().id(), versionIds);
    }

    @PostMapping("/v1/reading/{versionId}/checks/{checkId}")
    @Operation(summary = "Answer a check; returns correct, or the right answer and its explanation (FR-L-05)")
    Reading.AnswerResult answer(@PathVariable UUID versionId, @PathVariable UUID checkId, @RequestBody AnswerInput in) {
        return reading.answer(client(), versionId, checkId, in.option());
    }

    @PostMapping("/v1/reading/events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Time per card against a random device ID, not the account (FR-L-09)")
    ReadingAnalytics.Accepted events(@RequestBody ReadingAnalytics.Batch batch) {
        return analytics.record(client(), batch);
    }

    private Optional<UUID> client() {
        return actor.current().filter(a -> "client".equals(a.type())).map(Actor::id);
    }
}
