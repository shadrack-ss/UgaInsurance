package ug.ugainsurance.content;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the dashboard reads and sends for products, versions and cards. */
public final class ContentViews {

    private ContentViews() {
    }

    public record Person(UUID id, String name, String role) {
    }

    /** activeFrom and reason apply only to a live product, whose changes go to compliance (FR-S-10). */
    public record ProductInput(String code, String name, String summary, String category, String businessClass,
                               Integer claimNoticeDays, List<String> paymentFrequencies, OffsetDateTime activeFrom,
                               String reason, Integer graceDays, Integer pauseDays, Integer cancelAfterDays,
                               List<Map<String, Object>> claimTypes) {
    }

    public record PendingChange(UUID changeId, int version, String status, OffsetDateTime activeFrom,
                                OffsetDateTime requestedAt, Map<String, Object> proposed) {
    }

    public record VersionRef(UUID id, int versionNo, String status, OffsetDateTime publishedAt, OffsetDateTime submittedAt) {
    }

    public record ProductRow(UUID id, String code, String name, String summary, String category, String businessClass,
                             Integer claimNoticeDays, List<String> paymentFrequencies, VersionRef live, VersionRef open,
                             PendingChange pendingChange, int graceDays, int pauseDays, int cancelAfterDays,
                             List<Map<String, Object>> claimTypes) {
    }

    public record CheckInput(String question, List<String> options, Integer correctIndex, String explanation) {
    }

    public record CardInput(String type, String eyebrow, String title, String body, List<Map<String, Object>> points,
                            String example, String clauseRef, Boolean keyFact, Boolean critical, CheckInput check) {
    }

    public record CardView(UUID id, int position, String type, String eyebrow, String title, String body,
                           List<Map<String, Object>> points, String example, String clauseRef, boolean keyFact,
                           boolean critical, int words, CheckInput check) {
    }

    public record FlagView(UUID id, String term, String status, String resolution, String note,
                           CardSide covered, CardSide notCovered, Person resolvedBy, OffsetDateTime resolvedAt) {
    }

    public record CardSide(UUID cardId, int position, String title, String text) {
    }

    public record ChecklistItem(String key, String label, boolean ok, String detail) {
    }

    public record VersionMeta(String title, String policyWording, List<String> threePoints) {
    }

    public record VersionView(UUID id, UUID productId, String productName, String language, int versionNo, String status,
                              String title, String policyWording, List<String> threePoints,
                              Person createdBy, Person submittedBy, OffsetDateTime submittedAt,
                              Person approvedBy, OffsetDateTime approvedAt, OffsetDateTime publishedAt, OffsetDateTime publishAt,
                              String reviewNote, Person sentBackBy, OffsetDateTime sentBackAt, OffsetDateTime updatedAt,
                              int keyFacts, int detailCards, int checks, int minutesToRead,
                              List<CardView> cards, List<FlagView> flags, List<ChecklistItem> checklist,
                              List<VersionRef> history) {
    }
}
