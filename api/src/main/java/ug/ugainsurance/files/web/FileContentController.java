package ug.ugainsurance.files.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.files.Files;

@RestController
@Tag(name = "Files")
class FileContentController {

    private final Files files;

    FileContentController(Files files) {
        this.files = files;
    }

    @GetMapping("/v1/files/{id}/content")
    @Operation(summary = "A file through its signed 15-minute link (SDD 5.2.3 iv)")
    ResponseEntity<byte[]> content(@PathVariable UUID id, @RequestParam long expires, @RequestParam String sig) {
        Files.Content c = files.open(id, expires, sig);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "inline")
                .body(c.bytes());
    }
}
