package ug.ugainsurance.payments;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Stands in for MTN MoMo and Airtel Money (plan: mock outside services, keep the interfaces).
 * A request waits like a real prompt on the payer's phone until it is answered: approved,
 * declined, or not enough money. Answering builds the callback the provider would send, signed
 * with the shared secret, so it goes through the same check as a real one. A prompt nobody
 * answers stays pending, and the reconciliation job times it out after 10 minutes.
 */
@Component
public class MockMobileMoney implements MobileMoney {

    public static final Map<String, String> ANSWERS = Map.of(
            "approve", "successful", "decline", "failed", "insufficient_funds", "failed");

    /** A prompt waiting on the (pretend) payer's phone. */
    public record Prompt(String reference, String provider, String phone, long amountUgx, String providerReference,
                         String status, String reason) {
    }

    /** A callback ready to deliver: body and the headers the provider would send. */
    public record Callback(String provider, String body, long timestamp, String signature) {
    }

    private final Map<String, Prompt> prompts = new ConcurrentHashMap<>();
    private final CallbackSignature signature;
    private final ObjectMapper json;

    MockMobileMoney(CallbackSignature signature, ObjectMapper json) {
        this.signature = signature;
        this.json = json;
    }

    @Override
    public String requestToPay(Request r) {
        String providerRef = ("mtn".equals(r.provider()) ? "MP" : "AM") + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        prompts.put(r.reference(), new Prompt(r.reference(), r.provider(), r.phone(), r.amountUgx(), providerRef, "pending", null));
        return providerRef;
    }

    @Override
    public Status status(String provider, String reference) {
        Prompt p = prompts.get(reference);
        if (p == null) {
            return new Status("pending", null, null);
        }
        return new Status(p.status(), p.providerReference(), p.reason());
    }

    /** Prompts still waiting for an answer, newest last. */
    public List<Prompt> waiting() {
        return prompts.values().stream().filter(p -> "pending".equals(p.status())).toList();
    }

    public Prompt prompt(String reference) {
        return prompts.get(reference);
    }

    /**
     * The payer answers the prompt. Returns the signed callback to deliver, or null when there is
     * no such prompt or it was already answered.
     */
    public Callback answer(String reference, String answer) {
        String status = ANSWERS.get(answer);
        if (status == null) {
            throw new IllegalArgumentException("Answer approve, decline or insufficient_funds");
        }
        Prompt[] answered = new Prompt[1];
        prompts.computeIfPresent(reference, (k, p) -> {
            if (!"pending".equals(p.status())) {
                return p;
            }
            String reason = "successful".equals(status) ? null : answer.equals("decline") ? "declined" : answer;
            answered[0] = new Prompt(p.reference(), p.provider(), p.phone(), p.amountUgx(), p.providerReference(), status, reason);
            return answered[0];
        });
        Prompt p = answered[0];
        if (p == null) {
            return null;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reference", p.reference());
        body.put("providerReference", p.providerReference());
        body.put("status", p.status());
        body.put("reason", p.reason());
        body.put("amount", p.amountUgx());
        String text = json.writeValueAsString(body);
        long now = Instant.now().getEpochSecond();
        return new Callback(p.provider(), text, now, signature.sign(now, text));
    }
}
