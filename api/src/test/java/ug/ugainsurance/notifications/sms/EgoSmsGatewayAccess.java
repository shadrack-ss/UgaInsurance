package ug.ugainsurance.notifications.sms;

import org.springframework.web.client.RestClient;

/** Lets tests in other packages build an EgoSmsGateway against a mock server. */
public final class EgoSmsGatewayAccess {

    private EgoSmsGatewayAccess() {
    }

    public static EgoSmsGateway create(SmsProperties.EgoSms account, RestClient.Builder builder) {
        return new EgoSmsGateway(account, builder);
    }
}
