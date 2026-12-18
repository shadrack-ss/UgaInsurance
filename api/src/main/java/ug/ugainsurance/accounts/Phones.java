package ug.ugainsurance.accounts;

import ug.ugainsurance.notifications.UgandaMsisdn;
import ug.ugainsurance.shared.web.ApiException;

/** Client phone numbers are stored as +256XXXXXXXXX (the clients table checks this). */
final class Phones {

    private Phones() {
    }

    static String e164(String raw) {
        return UgandaMsisdn.e164(raw == null ? "" : raw)
                .orElseThrow(() -> ApiException.badRequest("invalid_phone", "Enter a Ugandan mobile number, like 0772 123 456", "phone"));
    }

    /** +256 772 ••• 456, as screen 37 shows it. */
    static String masked(String e164) {
        return e164.substring(0, 4) + " " + e164.substring(4, 7) + " ••• " + e164.substring(e164.length() - 3);
    }
}
