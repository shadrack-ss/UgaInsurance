package ug.ugainsurance.payments;

/**
 * A mobile money provider (EIR-01, EIR-02): ask the payer's phone for a payment, and check a
 * payment's status. The money goes to the insurer's merchant account; UgaInsurance holds none.
 * For the demo the only implementation is {@link MockMobileMoney}; MTN MoMo and Airtel Money
 * adapters plug in behind this interface later.
 */
public interface MobileMoney {

    /** A request for {@code amountUgx} from {@code phone} (E.164), under our {@code reference}. */
    record Request(String reference, String provider, String phone, long amountUgx) {
    }

    /** What the provider says now: pending, successful or failed (with its reason code). */
    record Status(String status, String providerReference, String reason) {
    }

    /** Sends the prompt to the payer's phone; returns the provider's transaction ID. */
    String requestToPay(Request request);

    /** The status check, used when no callback came (SDD 3.2.3). */
    Status status(String provider, String reference);
}
