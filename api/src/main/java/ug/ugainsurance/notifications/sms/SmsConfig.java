package ug.ugainsurance.notifications.sms;

import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ug.ugainsurance.notifications.SmsSender;

import java.util.Optional;

/**
 * Chooses how an SMS leaves the building: the mock outbox, or EgoSMS once credentials are set.
 *
 * <p>The mock is always built, so development and every test run without a provider, and so a message
 * is never sent to a real phone by accident. The live gateway is built only when the EgoSMS username is
 * set ({@code EGOSMS_USERNAME}); {@link SmsSender} then decides, per message, whether to really send
 * (live), keep it back (demo-blocked) or send only to an allow-list of numbers (EIR-03).
 */
@Configuration
@EnableConfigurationProperties(SmsProperties.class)
class SmsConfig {

    @Bean
    MockSmsGateway mockSmsGateway() {
        return new MockSmsGateway();
    }

    @Bean
    SmsSender smsSender(SmsProperties properties, MockSmsGateway mock) {
        Optional<SmsGateway> live = properties.egosms().configured()
                ? Optional.of(new EgoSmsGateway(properties.egosms()))
                : Optional.empty();
        return new SmsSender(properties, live, mock);
    }

    /** {@code /actuator/info} shows "sms": mock, demo-blocked, live or live (allow-list of N). */
    @Bean
    InfoContributor smsInfo(SmsSender sender) {
        return builder -> builder.withDetail("sms", sender.status());
    }
}
