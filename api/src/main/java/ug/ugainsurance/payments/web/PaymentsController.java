package ug.ugainsurance.payments.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.payments.PaymentViews.PaymentView;
import ug.ugainsurance.payments.PaymentViews.PolicyAccount;
import ug.ugainsurance.payments.PaymentViews.PolicyRow;
import ug.ugainsurance.payments.PaymentViews.Receipt;
import ug.ugainsurance.payments.Payments;
import ug.ugainsurance.shared.security.CurrentActor;

/**
 * HTTP face of Pay: GET /v1/policies, GET /v1/policies/{id}, POST /v1/policies/{id}/payments, GET
 * /v1/payments/{id}, GET /v1/payments/{id}/receipt.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (client token, checked by SecurityConfig)
 * who is calling, hands over to Payments, and returns what it gives back. Every rule, role check and state
 * change lives in the service, so the same rule holds however it is reached (SDD 2.2).
 */
@RestController
@Tag(name = "Pay")
class PaymentsController {

    record PayInput(String provider, String phone) {
    }

    private final Payments payments;
    private final CurrentActor actor;

    PaymentsController(Payments payments, CurrentActor actor) {
        this.payments = payments;
        this.actor = actor;
    }

    @GetMapping("/v1/policies")
    @Operation(summary = "The client's policies and what is due on each")
    List<PolicyRow> policies() {
        return payments.policies(client());
    }

    @GetMapping("/v1/policies/{id}")
    @Operation(summary = "A policy with its premium breakdown, instalments and payment history (FR-M-04)")
    PolicyAccount policy(@PathVariable UUID id) {
        return payments.account(client(), id);
    }

    @PostMapping("/v1/policies/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Pay what is due by mobile money; send an Idempotency-Key (FR-M-01, NFR-R-01)")
    PaymentView pay(@PathVariable UUID id, @RequestBody PayInput in) {
        return payments.pay(client(), id, in == null ? null : in.provider(), in == null ? null : in.phone());
    }

    @GetMapping("/v1/payments/{id}")
    @Operation(summary = "Where a payment stands; checks with the provider while it waits")
    PaymentView payment(@PathVariable UUID id) {
        return payments.get(client(), id);
    }

    @GetMapping("/v1/payments/{id}/receipt")
    @Operation(summary = "The receipt of a successful payment (FR-M-03)")
    Receipt receipt(@PathVariable UUID id) {
        return payments.receipt(client(), id);
    }

    private UUID client() {
        return actor.require().id();
    }
}
