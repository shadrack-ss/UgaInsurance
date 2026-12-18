package ug.ugainsurance.notifications;

import java.util.Optional;

/**
 * Ugandan mobile numbers in the digits-only international form EgoSMS expects.
 * "0772123456", "+256 772 123 456" and "772123456" all become "256772123456".
 */
public final class UgandaMsisdn {

    private UgandaMsisdn() {
    }

    public static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String digits = input.replaceAll("\\D", "");
        String msisdn;
        if (digits.startsWith("256") && digits.length() == 12) {
            msisdn = digits;
        } else if (digits.startsWith("0") && digits.length() == 10) {
            msisdn = "256" + digits.substring(1);
        } else if (digits.length() == 9 && !digits.startsWith("0")) {
            msisdn = "256" + digits;
        } else {
            return Optional.empty();
        }
        // Mobile numbers start with 7 after the country code
        return msisdn.charAt(3) == '7' ? Optional.of(msisdn) : Optional.empty();
    }

    /** The +256 form stored in clients.phone. */
    public static Optional<String> e164(String input) {
        return normalize(input).map(m -> "+" + m);
    }
}
