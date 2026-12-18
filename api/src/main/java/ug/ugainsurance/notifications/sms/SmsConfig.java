package ug.ugainsurance.notifications.sms;

import org.springframework.boot.actuate.info.InfoContributor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ug.ugainsurance.notifications.SmsSender;

import java.util.Optional;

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
