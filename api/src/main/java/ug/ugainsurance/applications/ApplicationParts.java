package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ug.ugainsurance.applications.ApplicationViews.Beneficiary;
import ug.ugainsurance.applications.ApplicationViews.Decline;
import ug.ugainsurance.applications.ApplicationViews.Document;
import ug.ugainsurance.applications.ApplicationViews.FrequencyOption;
import ug.ugainsurance.applications.ApplicationViews.InfoRequest;
import ug.ugainsurance.applications.ApplicationViews.Quote;
import ug.ugainsurance.applications.ApplicationViews.Stage;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ApplicationDocument;
import ug.ugainsurance.applications.infrastructure.ApplicationDocumentRepository;
import ug.ugainsurance.applications.infrastructure.BeneficiaryRepository;
import ug.ugainsurance.applications.infrastructure.QuoteRepository;
import ug.ugainsurance.applications.ApplicationViews.Renewal;
import ug.ugainsurance.applications.domain.Policy;
import ug.ugainsurance.applications.infrastructure.PolicyRepository;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.files.Files;
import ug.ugainsurance.staff.StaffDirectory;

/** Pieces of an application shown to both the client and staff. */
@Component
class ApplicationParts {

    /**
     * How many instalments make a year for each way to pay. The yearly premium is divided by this (FR-P-04, FR-M-05).
     */
    static final Map<String, Integer> PAYMENTS_A_YEAR = Map.of("monthly", 12, "quarterly", 4, "half_yearly", 2, "yearly", 1);

    private final ApplicationDocumentRepository documents;
    private final BeneficiaryRepository beneficiaries;
    private final QuoteRepository quotes;
    private final Files files;
    private final StaffDirectory staff;
    private final PolicyRepository policies;
    private final PublishedContent content;

    ApplicationParts(ApplicationDocumentRepository documents, BeneficiaryRepository beneficiaries, QuoteRepository quotes,
                     Files files, StaffDirectory staff, PolicyRepository policies, PublishedContent content) {
        this.documents = documents;
        this.beneficiaries = beneficiaries;
        this.quotes = quotes;
        this.files = files;
        this.staff = staff;
        this.policies = policies;
        this.content = content;
    }

    List<ApplicationDocument> documentRows(UUID applicationId) {
        return documents.findByApplicationIdOrderByCreatedAtAsc(applicationId);
    }

    /** Documents with a 15-minute link each; health documents only when the viewer may see them. */
    List<Document> documents(UUID applicationId, boolean includeHealth) {
        List<Document> out = new ArrayList<>();
        for (ApplicationDocument d : documentRows(applicationId)) {
            boolean health = Boolean.TRUE.equals(d.getIsHealth());
            if (health && !includeHealth) {
                continue;
            }
            Files.FileInfo f = files.find(d.getFileId()).orElse(null);
            if (f == null) {
                continue;
            }
            out.add(new Document(d.getId(), d.getFieldKey(), d.getKind(), f.contentType(), f.sizeBytes(), d.getTakenAt(),
                    d.getGps() == null ? null : d.getGps().getY(), d.getGps() == null ? null : d.getGps().getX(),
                    health, files.link(d.getFileId()).url(), d.getCreatedAt()));
        }
        return out;
    }

    List<Beneficiary> beneficiaries(UUID applicationId) {
        return beneficiaries.findByApplicationIdOrderByCreatedAtAsc(applicationId).stream()
                .map(b -> new Beneficiary(b.getId(), b.getFirstName(), b.getMiddleName(), b.getSurname(), b.getRelationship(),
                        b.getPhone(), b.getSharePercent()))
                .toList();
    }

    List<Quote> quotes(UUID applicationId) {
        return quotes.findByApplicationIdOrderByCreatedAtDesc(applicationId).stream().map(this::quote).toList();
    }

    /** The offer the client can act on: the newest quote not superseded. */
    Quote currentQuote(UUID applicationId) {
        return quotes(applicationId).stream().filter(q -> !"superseded".equals(q.status())).findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private Quote quote(ug.ugainsurance.applications.domain.Quote q) {
        StaffDirectory.Person by = staff.find(q.getIssuedById()).orElse(null);
        List<FrequencyOption> options = options(q);
        return new Quote(q.getId(), q.getPremiumUgx(), q.getSumInsuredUgx(), q.getExcessUgx(), q.getInsuredSummary(),
                (Map<String, Object>) (Map<String, ?>) q.getTerms(), options, q.getCoverStart(), q.getValidUntil(),
                by == null ? null : by.name(), by == null ? null : by.role(), q.getStatus(), q.getCreatedAt());
    }

    /** The ways to pay a quote offers, as stored when it was issued. */
    static List<FrequencyOption> options(ug.ugainsurance.applications.domain.Quote q) {
        return q.getFrequencyOptions().stream().map(m -> new FrequencyOption(
                String.valueOf(m.get("frequency")), ((Number) m.get("instalment_ugx")).longValue(),
                ((Number) m.get("payments")).intValue(), ((Number) m.get("total_ugx")).longValue())).toList();
    }

    /** One instalment per allowed frequency, with the product's loading (FR-P-04, FR-M-05). */
    static List<FrequencyOption> frequencies(long yearlyPremium, List<Map<String, Object>> productFrequencies) {
        List<FrequencyOption> out = new ArrayList<>();
        for (Map<String, Object> f : productFrequencies) {
            String name = String.valueOf(f.get("frequency"));
            Integer n = PAYMENTS_A_YEAR.get(name);
            if (n == null || Boolean.FALSE.equals(f.get("enabled"))) {
                continue;
            }
            double loading = f.get("loading_pct") instanceof Number l ? l.doubleValue() : 0;
            long instalment = (long) Math.ceil(yearlyPremium * (1 + loading / 100.0) / n);
            out.add(new FrequencyOption(name, instalment, n, instalment * n));
        }
        out.sort((a, b) -> Integer.compare(a.payments(), b.payments()));
        if (out.isEmpty()) {
            out.add(new FrequencyOption("yearly", yearlyPremium, 1, yearlyPremium));
        }
        return out;
    }

    /** The year being renewed, beside what is offered now; null when this is not a renewal. */
    @SuppressWarnings("unchecked")
    Renewal renewal(Application a) {
        if (a.getRenewsPolicyId() == null) {
            return null;
        }
        Policy last = policies.findByIdAndInsurerId(a.getRenewsPolicyId(), a.getInsurerId()).orElseThrow();
        ug.ugainsurance.applications.domain.Quote was = last.getConfirmation().getQuote();
        String note = quotes.findByApplicationIdOrderByCreatedAtDesc(a.getId()).stream()
                .filter(q -> !"superseded".equals(q.getStatus())).findFirst()
                .map(ug.ugainsurance.applications.domain.Quote::getRenewalNote).orElse(null);
        return new Renewal(last.getId(), last.getNumber(), last.getEndDate(), was.getPremiumUgx(), was.getSumInsuredUgx(),
                was.getExcessUgx(), (Map<String, Object>) (Map<String, ?>) was.getTerms(), last.getContentVersionId(),
                !last.getContentVersionId().equals(a.getContentVersionId()),
                content.servedTerms(a.getProductId(), monthsCovered(last)), note);
    }

    /** Unbroken months of cover up to the end of this policy, counting the years it renewed. */
    private long monthsCovered(Policy last) {
        LocalDate since = last.getStartDate();
        UUID earlier = last.getConfirmation().getQuote().getApplication().getRenewsPolicyId();
        while (earlier != null) {
            Policy p = policies.findByIdAndInsurerId(earlier, last.getInsurerId()).orElseThrow();
            since = p.getStartDate();
            earlier = p.getConfirmation().getQuote().getApplication().getRenewsPolicyId();
        }
        return ChronoUnit.MONTHS.between(since, last.getEndDate().plusDays(1));
    }

    static InfoRequest infoRequest(Application a) {
        if (a.getInfoRequestedAt() == null) {
            return null;
        }
        return new InfoRequest(a.getInfoRequestNote(), a.getInfoRequestedAt(), a.getInfoDueAt(), a.getInfoReplyNote(),
                a.getInfoRepliedAt());
    }

    static Decline decline(Application a) {
        if (!ApplicationStates.DECLINED.equals(a.getStatus())) {
            return null;
        }
        return new Decline(a.getDecisionReason(), a.getDeclineGuideline(), a.getReapplyAfter(), ApplicationViews.HOW_TO_COMPLAIN);
    }

    /**
     * The stage the client sees (FR-P-11): sent, underwriter review, quote ready, sign and pay.
     * A decline waiting for the second underwriter still reads "Underwriter review": the client
     * is told only once it is agreed (FR-P-13).
     */
    static String clientStage(String status) {
        return switch (status) {
            case "draft" -> "Draft";
            case "submitted", "visit_booked", "decline_awaiting_approval" -> "Underwriter review";
            case "info_requested" -> "More information needed";
            case "quoted" -> "Quote ready";
            case "confirmed", "signed" -> "Sign and pay";
            case "active" -> "Cover active";
            case "declined" -> "Declined";
            case "expired" -> "Quote expired";
            case "withdrawn" -> "Withdrawn";
            default -> status;
        };
    }

    static List<Stage> stages(String status) {
        int at = switch (status) {
            case "draft" -> 0;
            case "submitted", "visit_booked", "decline_awaiting_approval", "info_requested" -> 2;
            case "quoted" -> 3;
            case "confirmed", "signed" -> 4;
            case "active" -> 5;
            default -> -1;
        };
        String[][] steps = {{"sent", "Sent"}, {"review", "Underwriter review"}, {"quote", "Quote ready"}, {"sign", "Sign and pay"}};
        List<Stage> out = new ArrayList<>();
        for (int i = 0; i < steps.length; i++) {
            int n = i + 1;
            String state = at < 0 ? "stopped" : n < at ? "done" : n == at ? "current" : "todo";
            if (at == 2 && n == 1) {
                state = "done";
            }
            out.add(new Stage(steps[i][0], steps[i][1], state));
        }
        return out;
    }
}
