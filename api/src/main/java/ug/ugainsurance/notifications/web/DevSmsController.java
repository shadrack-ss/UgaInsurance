package ug.ugainsurance.notifications.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.notifications.SmsSendException;
import ug.ugainsurance.notifications.SmsSender;
import ug.ugainsurance.notifications.sms.MockSmsGateway;
import ug.ugainsurance.shared.web.ApiException;

import java.util.List;
import java.util.Map;

/**
 * Development only (dev profile): read the mock outbox, so sign-in codes can be used locally,
 * and send one test SMS to check the EgoSMS account. In a demo environment the test SMS
 * reaches only allow-listed numbers, like every other SMS.
 */
@RestController
@Profile("dev")
@RequestMapping("/dev/sms")
class DevSmsController {

    private final SmsSender sender;
    private final MockSmsGateway mock;

    DevSmsController(SmsSender sender, MockSmsGateway mock) {
        this.sender = sender;
        this.mock = mock;
    }

    record TestSms(@NotBlank String to, @NotBlank @Size(max = 160) String message) {
    }

    @GetMapping("/status")
    Map<String, String> status() {
        return Map.of("sms", sender.status());
    }

    @GetMapping("/outbox")
    List<MockSmsGateway.Sent> outbox() {
        return mock.outbox();
    }

    @PostMapping("/test")
    Map<String, Object> test(@Valid @RequestBody TestSms request) {
        try {
            SmsSender.Outcome outcome = sender.send(request.to(), request.message(), null);
            return Map.of(
                    "sms", sender.status(),
                    "sentForReal", outcome.sentForReal(),
                    "cost", outcome.cost() == null ? "n/a" : outcome.cost());
        } catch (IllegalArgumentException badNumber) {
            throw ApiException.badRequest("invalid_phone", "Not a Ugandan mobile number", "to");
        } catch (SmsSendException refused) {
            throw new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY, "sms_refused", refused.getMessage());
        }
    }
}
