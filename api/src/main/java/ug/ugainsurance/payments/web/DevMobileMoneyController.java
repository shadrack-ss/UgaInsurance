package ug.ugainsurance.payments.web;

import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.payments.MockMobileMoney;
import ug.ugainsurance.payments.Payments;
import ug.ugainsurance.shared.web.ApiException;

/**
 * Development only (dev profile): answer the pretend mobile money prompt as the payer would,
 * on their phone. The answer goes back as a signed callback through the same check as a real one.
 */
@RestController
@Profile("dev")
@RequestMapping("/dev/mobile-money")
class DevMobileMoneyController {

    record Answer(String answer) {
    }

    private final MockMobileMoney mock;
    private final Payments payments;

    DevMobileMoneyController(MockMobileMoney mock, Payments payments) {
        this.mock = mock;
        this.payments = payments;
    }

    @GetMapping
    List<MockMobileMoney.Prompt> waiting() {
        return mock.waiting();
    }

    @PostMapping("/{reference}")
    Map<String, Object> answer(@PathVariable String reference, @RequestBody Answer in) {
        String answer = in == null || in.answer() == null ? "" : in.answer();
        if (!MockMobileMoney.ANSWERS.containsKey(answer)) {
            throw ApiException.badRequest("invalid_answer", "Answer approve, decline or insufficient_funds", "answer");
        }
        MockMobileMoney.Callback cb = mock.answer(reference, answer);
        if (cb == null) {
            throw ApiException.notFound("prompt_not_found", "No prompt is waiting with that reference");
        }
        boolean applied = payments.receiveCallback(cb.provider(), String.valueOf(cb.timestamp()), cb.signature(), cb.body());
        return Map.of("applied", applied);
    }
}
