package ug.ugainsurance.payments;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** What the API returns about payments and a policy's account. */
public final class PaymentViews {

    private PaymentViews() {
    }

    /**
     * One payment and where it stands: initiated, pending, successful, failed (the provider said
     * no) or timed out (no answer in 10 minutes; it may still arrive).
     */
    public record PaymentView(UUID id, UUID policyId, String policyNumber, String reference, String provider,
                              String providerLabel, String payerPhone, long amountUgx, String status, String statusLabel,
                              String failureReason, String receiptNo, OffsetDateTime initiatedAt, OffsetDateTime paidAt,
                              OffsetDateTime timedOutAt, boolean canRetry, LocalDate dueDate) {
    }

    /** How the premium is made up (FR-M-04). */
    public record Breakdown(long yearlyPremiumUgx, String frequency, int payments, long instalmentUgx,
                            long totalAYearUgx, long extraForInstalmentsUgx, long paidUgx, long remainingUgx) {
    }

    public record Instalment(LocalDate dueDate, long amountUgx, String status) {
    }

    /** A policy with its money: breakdown, instalments and every payment tried (FR-M-04). */
    public record PolicyAccount(UUID id, String number, String status, String statusLabel, String productTitle,
                                String category, String insuredSummary, long sumInsuredUgx, long excessUgx,
                                LocalDate startDate, LocalDate endDate, OffsetDateTime signedAt,
                                OffsetDateTime activatedAt, UUID applicationId, Breakdown breakdown,
                                List<Instalment> schedule, List<PaymentView> payments, Long amountDueUgx,
                                LocalDate nextDueDate, PaymentView openPayment) {
    }

    public record PolicyRow(UUID id, String number, String productTitle, String category, String status,
                            String statusLabel, LocalDate startDate, LocalDate endDate, Long amountDueUgx) {
    }

    /** The receipt shown in the app; the SMS carries only its number (FR-M-03, FR-N-04). */
    public record Receipt(String receiptNo, String policyNumber, String productTitle, String paidBy, String payerPhone,
                          long amountUgx, String providerLabel, String providerReference, OffsetDateTime paidAt,
                          LocalDate coverFrom, LocalDate coverTo, String frequency, LocalDate nextDueDate,
                          Long nextAmountUgx) {
    }
}
