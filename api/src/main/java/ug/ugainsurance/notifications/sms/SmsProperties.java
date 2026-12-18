package ug.ugainsurance.notifications.sms;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * SMS settings, under {@code ugainsurance.sms}. Credentials come only from the environment
 * (EGOSMS_USERNAME, EGOSMS_PASSWORD), never from a file in git.
 *
 * @param egosms          the EgoSMS account; without username and password SMS stays in mock mode
 * @param demoEnvironment true where the data is made up (dev, staging): real SMS then goes only to
 *                        numbers on the allow-list, because made-up numbers may belong to real people
 * @param allowlist       the only numbers that receive a real SMS in a demo environment (any format)
 */
@ConfigurationProperties(prefix = "ugainsurance.sms")
public record SmsProperties(EgoSms egosms, boolean demoEnvironment, List<String> allowlist) {

    public SmsProperties {
        egosms = egosms == null ? new EgoSms(null, null, null, null) : egosms;
        allowlist = allowlist == null ? List.of() : allowlist;
    }

    /**
     * @param apiUrl   empty for an account on the older platform (www.egosms.co);
     *                 https://comms.egosms.co/api/v1/json/ for an account made on the newer one
     * @param senderId default sender name (max 11 characters); EgoSMS may need to approve it
     */
    public record EgoSms(String username, String password, String senderId, String apiUrl) {

        public static final String OLDER_PLATFORM_URL = "https://www.egosms.co/api/v1/json/";

        public boolean configured() {
            return username != null && !username.isBlank() && password != null && !password.isBlank();
        }

        public String effectiveApiUrl() {
            return apiUrl == null || apiUrl.isBlank() ? OLDER_PLATFORM_URL : apiUrl;
        }

        public String effectiveSenderId() {
            return senderId == null || senderId.isBlank() ? "UgaInsure" : senderId;
        }
    }
}
