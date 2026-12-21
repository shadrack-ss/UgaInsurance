package ug.ugainsurance.exports;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.export.CoreExportSource;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * CSV files of new and changed policies, payments and claims for the insurer's core system (FR-S-05, EIR-05).
 * A person can download any of them; a daily job also writes all three to a folder the core system reads, when
 * {@code ugainsurance.exports.dir} is set.
 *
 * <p>Every download is written to the audit log with its kind and row count. Cells that a spreadsheet would run
 * as a formula (starting with =, +, - or @) are prefixed with an apostrophe, so a name typed as a formula is shown
 * and never executed when finance opens the file.
 */
@Service
@Transactional(readOnly = true)
public class CoreExports {

    static final String[] ROLES = {Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR};

    /** The daily file covers the day before and the day so far, so a run that failed once is caught up by the next. */
    static final int DAILY_LOOKBACK_DAYS = 2;

    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");

    public record Csv(String fileName, String text, int rows) {
    }

    private final Map<String, CoreExportSource> sources;
    private final AuditLog audit;
    private final String dir;

    CoreExports(List<CoreExportSource> sources, AuditLog audit, @Value("${ugainsurance.exports.dir:}") String dir) {
        this.sources = sources.stream().collect(Collectors.toMap(CoreExportSource::kind, s -> s));
        this.audit = audit;
        this.dir = dir;
    }

    public List<String> kinds() {
        return sources.keySet().stream().sorted().toList();
    }

    /** One file for a person to download. {@code since} defaults to the start of today in Kampala. */
    @Transactional
    public Csv download(Actor actor, String kind, LocalDate since) {
        Roles.require(actor, ROLES);
        CoreExportSource s = sources.get(kind);
        if (s == null) {
            throw ApiException.notFound("unknown_export", "Choose one of: " + String.join(", ", kinds()));
        }
        LocalDate from = since == null ? LocalDate.now(KAMPALA) : since;
        Csv csv = build(s, from.atStartOfDay(KAMPALA).toOffsetDateTime());
        audit.record(actor, "core_export_downloaded", "exports", null, Map.of("kind", kind, "rows", csv.rows(), "since", from.toString()));
        return csv;
    }

    /** The daily run for one insurer: writes each kind to the folder. Returns how many files were written. */
    public int writeDaily() {
        if (dir == null || dir.isBlank()) {
            return 0;
        }
        OffsetDateTime since = LocalDate.now(KAMPALA).minusDays(DAILY_LOOKBACK_DAYS).atStartOfDay(KAMPALA).toOffsetDateTime();
        int n = 0;
        try {
            Path folder = Path.of(dir);
            Files.createDirectories(folder);
            for (CoreExportSource s : sources.values()) {
                Csv csv = build(s, since);
                Files.writeString(folder.resolve(s.kind() + "-" + LocalDate.now(KAMPALA) + ".csv"), csv.text(), StandardCharsets.UTF_8);
                n++;
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not write the daily export to " + dir, e);
        }
        audit.record(Actor.SYSTEM, "core_export_written", "exports", null, Map.of("files", n, "insurer", InsurerContext.require().toString()));
        return n;
    }

    private Csv build(CoreExportSource s, OffsetDateTime since) {
        List<List<String>> rows = s.rows(since);
        StringBuilder b = new StringBuilder();
        line(b, s.header());
        rows.forEach(r -> line(b, r));
        return new Csv(s.kind() + "-" + since.atZoneSameInstant(KAMPALA).toLocalDate() + ".csv", b.toString(), rows.size());
    }

    private static void line(StringBuilder b, List<String> cells) {
        b.append(cells.stream().map(CoreExports::cell).collect(Collectors.joining(","))).append("\r\n");
    }

    /** RFC 4180 quoting, plus the apostrophe that stops a spreadsheet running a cell as a formula. */
    static String cell(String raw) {
        String v = raw == null ? "" : raw;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
