package ug.ugainsurance.payments.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.payments.Payments;

/**
 * Where MTN and Airtel send payment results (EIR-02). Open to the internet, so every callback
 * must carry a valid, recent signature; the payment's reference tells us the insurer.
 */
@RestController
@Tag(name = "Pay")
class MobileMoneyCallbackController {

    public static final String SIGNATURE = "X-Signature";
    public static final String TIMESTAMP = "X-Timestamp";

    private final Payments payments;

    MobileMoneyCallbackController(Payments payments) {
        this.payments = payments;
    }

    @PostMapping("/v1/hooks/mobile-money/{provider}")
    @Operation(summary = "Signed payment result from the provider (HMAC-SHA256 of timestamp.body)")
    Map<String, Object> callback(@PathVariable String provider, @RequestBody String body,
                                 @RequestHeader(value = TIMESTAMP, required = false) String timestamp,
                                 @RequestHeader(value = SIGNATURE, required = false) String signature) {
        return Map.of("applied", payments.receiveCallback(provider, timestamp, signature, body));
    }
}
