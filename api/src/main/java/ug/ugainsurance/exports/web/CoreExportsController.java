package ug.ugainsurance.exports.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.exports.CoreExports;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of the core-system export (staff): GET /v1/staff/exports and GET /v1/staff/exports/{kind}.csv?since=.
 *
 * <p>Thin on purpose: CoreExports checks the role, builds the file and writes the audit entry (SDD 2.2).
 */
@RestController
@Tag(name = "Core system export (staff)")
class CoreExportsController {

    private final CoreExports exports;
    private final CurrentActor actor;

    CoreExportsController(CoreExports exports, CurrentActor actor) {
        this.exports = exports;
        this.actor = actor;
    }

    @GetMapping("/v1/staff/exports")
    List<String> kinds() {
        return exports.kinds();
    }

    @GetMapping("/v1/staff/exports/{kind}.csv")
    @Operation(summary = "New and changed rows since a date, as CSV for the core system (FR-S-05)")
    ResponseEntity<byte[]> download(@PathVariable String kind, @RequestParam(required = false) LocalDate since) {
        CoreExports.Csv csv = exports.download(actor.require(), kind, since);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv; charset=utf-8")).cacheControl(CacheControl.noStore())
                .header("Content-Disposition", "attachment; filename=\"" + csv.fileName() + "\"")
                .body(csv.text().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
