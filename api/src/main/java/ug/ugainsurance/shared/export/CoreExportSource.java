package ug.ugainsurance.shared.export;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * One table of the daily export to the insurer's core system (FR-S-05, EIR-05): the rows that are new or changed
 * since a time. Each module that owns such a record supplies its own, so the export grows with the system without
 * reading another module's tables. The insurer is already set in the context.
 *
 * <p>An export never holds health details: a claim's description and anything in a health answer stay out.
 */
public interface CoreExportSource {

    /** The file's name without the extension, also the kind asked for: {@code policies}, {@code payments}, {@code claims}. */
    String kind();

    List<String> header();

    /** Rows changed at or after {@code since}; every row has as many cells as the header has columns. */
    List<List<String>> rows(OffsetDateTime since);
}
