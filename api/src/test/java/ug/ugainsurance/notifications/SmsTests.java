package ug.ugainsurance.notifications;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import ug.ugainsurance.notifications.sms.EgoSmsGatewayAccess;
import ug.ugainsurance.notifications.sms.MockSmsGateway;
import ug.ugainsurance.notifications.sms.SmsGateway;
import ug.ugainsurance.notifications.sms.SmsProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** SMS rules ported from Mama Care: number format, mock/demo-blocked/live modes, EgoSMS answers. */
class SmsTests {

    @Nested
    class Numbers {

        @Test
        void ugandanFormatsBecomeTheInternationalDigits() {
            assertThat(UgandaMsisdn.normalize("0772123456")).contains("256772123456");
            assertThat(UgandaMsisdn.normalize("+256 772 123 456")).contains("256772123456");
            assertThat(UgandaMsisdn.normalize("772123456")).contains("256772123456");
            assertThat(UgandaMsisdn.e164("0701-234-567")).contains("+256701234567");
        }

        @Test
        void otherNumbersAreRefused() {
            assertThat(UgandaMsisdn.normalize("077212345")).isEmpty();      // 9 digits starting 0: mistyped
            assertThat(UgandaMsisdn.normalize("0412123456")).isEmpty();     // landline
            assertThat(UgandaMsisdn.normalize("+254712345678")).isEmpty();  // Kenya
            assertThat(UgandaMsisdn.normalize(null)).isEmpty();
        }
    }

    @Nested
    class Modes {

        final List<String> reallySent = new ArrayList<>();
        final SmsGateway fakeEgoSms = (msisdn, message, senderId) -> {
            reallySent.add(msisdn);
            return new SmsGateway.SmsResult("ego-1", 30.0);
        };
        final MockSmsGateway outbox = new MockSmsGateway();

        SmsSender sender(boolean credentials, boolean demo, List<String> allowlist) {
            SmsProperties props = new SmsProperties(
                    new SmsProperties.EgoSms(credentials ? "user" : null, credentials ? "pass" : null, null, null),
                    demo, allowlist);
            return new SmsSender(props, credentials ? Optional.of(fakeEgoSms) : Optional.empty(), outbox);
        }

        @Test
        void withoutCredentialsEverythingGoesToTheOutbox() {
            SmsSender sms = sender(false, false, List.of());
            assertThat(sms.status()).isEqualTo("mock");
            SmsSender.Outcome outcome = sms.send("0772123456", "Your code is 123456", null);
            assertThat(outcome.sentForReal()).isFalse();
            assertThat(outbox.outbox()).singleElement().satisfies(s -> assertThat(s.msisdn()).isEqualTo("256772123456"));
            assertThat(reallySent).isEmpty();
        }

        @Test
        void aDemoEnvironmentWithoutAnAllowListSendsNothingReal() {
            SmsSender sms = sender(true, true, List.of());
            assertThat(sms.status()).isEqualTo("demo-blocked");
            sms.send("0772123456", "hello", null);
            assertThat(reallySent).isEmpty();
            assertThat(outbox.outbox()).hasSize(1);
        }

        @Test
        void aDemoEnvironmentTextsOnlyAllowListedNumbers() {
            SmsSender sms = sender(true, true, List.of("+256 772 123 456"));
            assertThat(sms.status()).isEqualTo("live (allow-list of 1)");
            assertThat(sms.send("0772123456", "hello", null).sentForReal()).isTrue();
            assertThat(sms.send("0701234567", "hello", null).sentForReal()).isFalse();
            assertThat(reallySent).containsExactly("256772123456");
        }

        @Test
        void productionTextsAnyValidNumber() {
            SmsSender sms = sender(true, false, List.of());
            assertThat(sms.status()).isEqualTo("live");
            assertThat(sms.send("0701234567", "hello", null).sentForReal()).isTrue();
        }

        @Test
        void anInvalidNumberIsRefusedBeforeAnythingIsSent() {
            SmsSender sms = sender(true, false, List.of());
            assertThatThrownBy(() -> sms.send("12345", "hello", null)).isInstanceOf(IllegalArgumentException.class);
            assertThat(reallySent).isEmpty();
        }
    }

    @Nested
    class EgoSmsAnswers {

        final SmsProperties.EgoSms account = new SmsProperties.EgoSms("user", "pass", "UgaInsure", null);
        final RestClient.Builder builder = RestClient.builder();
        final MockRestServiceServer egoSms = MockRestServiceServer.bindTo(builder).build();
        final SmsGateway gateway = EgoSmsGatewayAccess.create(account, builder);

        @Test
        void sendsTheirJsonAndAcceptsStatusOk() {
            egoSms.expect(requestTo(SmsProperties.EgoSms.OLDER_PLATFORM_URL))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(content().json("""
                            {"method": "SendSms",
                             "userdata": {"username": "user", "password": "pass"},
                             "msgdata": [{"number": "256772123456", "message": "hi", "senderid": "UgaInsure", "priority": 1}]}
                            """))
                    .andRespond(withSuccess("""
                            {"Status": "OK", "Cost": 35, "MsgFollowUpUniqueCode": "abc123"}
                            """, MediaType.APPLICATION_JSON));

            SmsGateway.SmsResult result = gateway.send("256772123456", "hi", null);

            assertThat(result.cost()).isEqualTo(35.0);
            assertThat(result.providerMessageId()).isEqualTo("abc123");
            egoSms.verify();
        }

        @Test
        void http200WithARefusalIsAFailureThatNeverShowsTheText() {
            egoSms.expect(requestTo(SmsProperties.EgoSms.OLDER_PLATFORM_URL))
                    .andRespond(withSuccess("""
                            {"Status": "Failed", "Message": "Wrong Username or Password."}
                            """, MediaType.APPLICATION_JSON));

            assertThatThrownBy(() -> gateway.send("256772123456", "Your code is 482913", null))
                    .isInstanceOf(SmsSendException.class)
                    .hasMessageContaining("Wrong Username or Password.")
                    .hasMessageNotContaining("482913");
        }

        @Test
        void aNewerAccountUsesTheCommsAddress() {
            SmsProperties.EgoSms newer = new SmsProperties.EgoSms("u", "p", null, "https://comms.egosms.co/api/v1/json/");
            RestClient.Builder b = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(b).build();
            server.expect(requestTo("https://comms.egosms.co/api/v1/json/"))
                    .andRespond(withSuccess("{\"Status\": \"OK\"}", MediaType.APPLICATION_JSON));

            EgoSmsGatewayAccess.create(newer, b).send("256772123456", "hi", null);
            server.verify();
        }
    }
}
