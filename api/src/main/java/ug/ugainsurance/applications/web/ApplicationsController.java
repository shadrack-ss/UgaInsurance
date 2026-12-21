package ug.ugainsurance.applications.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ug.ugainsurance.applications.ApplicationViews.BeneficiaryInput;
import ug.ugainsurance.applications.ApplicationViews.ClientApplication;
import ug.ugainsurance.applications.ApplicationViews.ClientRow;
import ug.ugainsurance.applications.ApplicationViews.Document;
import ug.ugainsurance.applications.ClientApplications;
import ug.ugainsurance.applications.ProposalForms;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.shared.web.ApiException;

/**
 * HTTP face of Apply: GET /v1/products/{id}/form, POST /v1/applications, GET /v1/applications, GET
 * /v1/applications/{id}, PATCH /v1/applications/{id}, PUT /v1/applications/{id}/beneficiaries and more.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to ClientApplications / ProposalForms, and returns what it gives back. Every
 * rule, role check and state change lives in the service, so the same rule holds however it is reached (SDD
 * 2.2).
 */
@RestController
@Tag(name = "Apply")
class ApplicationsController {

    record StartInput(UUID productId, UUID versionId) {
    }

    record AnswersInput(Map<String, Object> answers) {
    }

    record SubmitInput(Boolean declaration) {
    }

    record ReplyInput(String note) {
    }

    private final ClientApplications applications;
    private final ProposalForms forms;
    private final CurrentActor actor;

    ApplicationsController(ClientApplications applications, ProposalForms forms, CurrentActor actor) {
        this.applications = applications;
        this.forms = forms;
        this.actor = actor;
    }

    @GetMapping("/v1/products/{id}/form")
    @Operation(summary = "The product's proposal form, with why each material question is asked (FR-P-01, FR-P-03)")
    ProposalForms.Form form(@PathVariable UUID id) {
        return forms.form(id);
    }

    @PostMapping("/v1/applications")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Start a draft, or return the open application for this product")
    ClientApplication start(@RequestBody StartInput in) {
        if (in == null || in.productId() == null) {
            throw ApiException.badRequest("product_required", "Choose the product to apply for", "productId");
        }
        return applications.start(client(), in.productId(), in.versionId());
    }

    @GetMapping("/v1/applications")
    @Operation(summary = "The client's applications and their stage (FR-P-11)")
    List<ClientRow> mine() {
        return applications.mine(client());
    }

    @GetMapping("/v1/applications/{id}")
    ClientApplication get(@PathVariable UUID id) {
        return applications.get(client(), id);
    }

    @PatchMapping("/v1/applications/{id}")
    @Operation(summary = "Save answers to the draft (FR-P-08)")
    ClientApplication save(@PathVariable UUID id, @RequestBody AnswersInput in) {
        return applications.saveAnswers(client(), id, in == null ? null : in.answers());
    }

    @PutMapping("/v1/applications/{id}/beneficiaries")
    @Operation(summary = "Name or replace the beneficiaries; shares must total 100 (FR-P-14)")
    ClientApplication beneficiaries(@PathVariable UUID id, @RequestBody List<BeneficiaryInput> people) {
        return applications.setBeneficiaries(client(), id, people);
    }

    @PostMapping(path = "/v1/applications/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload ID, photos and documents; photos of what is insured carry time and GPS (FR-P-02)")
    Document upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
                    @RequestParam(required = false) String fieldKey, @RequestParam(required = false) String kind,
                    @RequestParam(required = false) OffsetDateTime takenAt, @RequestParam(required = false) Double lat,
                    @RequestParam(required = false) Double lng, @RequestParam(defaultValue = "false") boolean medical)
            throws IOException {
        return applications.upload(client(), id, fieldKey, kind, file.getBytes(), takenAt, lat, lng, medical);
    }

    @DeleteMapping("/v1/applications/{id}/files/{documentId}")
    ClientApplication removeFile(@PathVariable UUID id, @PathVariable UUID documentId) {
        return applications.removeDocument(client(), id, documentId);
    }

    @PostMapping("/v1/applications/{id}/submit")
    @Operation(summary = "Send to the underwriter, with the declaration that the answers are true (FR-P-03)")
    ClientApplication submit(@PathVariable UUID id, @RequestBody SubmitInput in) {
        return applications.submit(client(), id, in == null ? null : in.declaration());
    }

    @PostMapping("/v1/applications/{id}/reply")
    @Operation(summary = "Answer a request for information; the clock starts again (FR-P-12)")
    ClientApplication reply(@PathVariable UUID id, @RequestBody ReplyInput in) {
        return applications.reply(client(), id, in == null ? null : in.note());
    }

    @PostMapping("/v1/applications/{id}/withdraw")
    ClientApplication withdraw(@PathVariable UUID id) {
        return applications.withdraw(client(), id);
    }

    private UUID client() {
        return actor.require().id();
    }
}
