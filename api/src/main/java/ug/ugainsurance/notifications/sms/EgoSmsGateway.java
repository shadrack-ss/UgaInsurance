package ug.ugainsurance.notifications.sms;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import ug.ugainsurance.notifications.SmsSendException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Sends SMS through EgoSMS (Pahappa Comms), the gateway used in Mama Care: one JSON POST per
 * message (method SendSms).
 *
 * EgoSMS answers HTTP 200 even when it refuses a message ("Wrong Username or Password.", no
 * credit, a bad number), so the body's {@code Status} is the only thing that says it was sent;
 * anything but "OK" throws. An account belongs to one of two platforms; see
 * {@link SmsProperties.EgoSms#apiUrl()}.
 */
public class EgoSmsGateway implements SmsGateway {

    /**
     * A provider that does not answer must not hold a request thread. After 20 seconds the send counts as failed
     * and SmsRetry tries again later.
     */
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private final SmsProperties.EgoSms account;
    private final RestClient http;

    public EgoSmsGateway(SmsProperties.EgoSms account) {
        this(account, RestClient.builder().requestFactory(timeoutFactory()));
    }

    /** For tests: a builder bound to a mock server. */
    EgoSmsGateway(SmsProperties.EgoSms account, RestClient.Builder builder) {
        this.account = account;
        this.http = builder.baseUrl(account.effectiveApiUrl()).build();
    }

    @Override
    public SmsResult send(String msisdn, String message, String senderId) {
        Map<String, Object> request = Map.of(
                "method", "SendSms",
                "userdata", Map.of("username", account.username(), "password", account.password()),
                "msgdata", List.of(Map.of(
                        "number", msisdn,
                        "message", message,
                        "senderid", senderId == null ? account.effectiveSenderId() : senderId,
                        "priority", 1)));
        Answer answer;
        try {
            answer = http.post()
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_HTML, MediaType.TEXT_PLAIN)
                    .body(request)
                    .retrieve()
                    .body(Answer.class);
        } catch (RestClientException e) {
            throw new SmsSendException("EgoSMS could not be reached: " + e.getClass().getSimpleName(), e);
        }
        if (answer == null || !"OK".equalsIgnoreCase(answer.Status())) {
            String reason = answer == null || answer.Message() == null ? "no answer" : answer.Message();
            throw new SmsSendException("EgoSMS refused the message: " + reason);
        }
        return new SmsResult(answer.MsgFollowUpUniqueCode(), answer.Cost());
    }

    /** EgoSMS's answer; field names are theirs. */
    record Answer(String Status, String Message, Double Cost, String MsgFollowUpUniqueCode) {
    }

    private static JdkClientHttpRequestFactory timeoutFactory() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }
}
