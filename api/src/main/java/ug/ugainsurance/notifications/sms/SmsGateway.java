package ug.ugainsurance.notifications.sms;

import ug.ugainsurance.notifications.SmsSendException;

/**
 * Something that delivers one SMS. {@link EgoSmsGateway} sends for real; {@link MockSmsGateway}
 * keeps messages in memory. Callers use {@link ug.ugainsurance.notifications.SmsSender}, which
 * picks the gateway and applies the safety rules.
 */
public interface SmsGateway {

    /**
     * @param msisdn  digits-only international number, e.g. 256772123456
     * @param message the text; never logged or stored by a gateway, because it may be a sign-in code
     * @throws SmsSendException when the gateway refuses or cannot be reached
     */
    SmsResult send(String msisdn, String message, String senderId);

    /** What the gateway said. {@code cost} is the credit charged, when the gateway reports it. */
    record SmsResult(String providerMessageId, Double cost) {
    }
}
