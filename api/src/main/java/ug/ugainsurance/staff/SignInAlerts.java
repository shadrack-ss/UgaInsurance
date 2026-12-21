package ug.ugainsurance.staff;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.ActorAuthentication;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Refused staff sign-ins (SDD 5.2.1 iv: "administrators are told"). Each refusal is written to
 * the audit log, in its own transaction so the refusal itself cannot roll it back, and
 * administrators see the recent ones on their dashboard.
 */
@Service
public class SignInAlerts {

    /**
     * The audit action a refused sign-in is recorded under; the administrator's list reads by it (SDD 5.2.1 iv).
     */
    static final String ACTION = "staff_sign_in_refused";

    public record Refusal(String reason, String account, String provider, OffsetDateTime at) {
    }

    private final AuditLog audit;

    public SignInAlerts(AuditLog audit) {
        this.audit = audit;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRefusal(ActorAuthentication auth) {
        Map<String, Object> d = new HashMap<>();
        d.put("reason", auth.problem());
        d.put("account", mask(auth.token().getClaimAsString("email")));
        d.put("provider", auth.token().getIssuer() == null ? null : auth.token().getIssuer().toString());
        d.put("subject", auth.token().getSubject());
        audit.record(Actor.SYSTEM, ACTION, "staff_users", null, d);
    }

    @Transactional(readOnly = true)
    public List<Refusal> recent(int days) {
        return audit.find(ACTION, OffsetDateTime.now().minusDays(days)).stream()
                .map(e -> new Refusal(String.valueOf(e.details().get("reason")), (String) e.details().get("account"),
                        (String) e.details().get("provider"), e.at())).toList();
    }

    /** grace.n@gmail.com → gr•••@gmail.com: enough to recognise, not a full address in the log. */
    static String mask(String email) {
        if (email == null || !email.contains("@")) {
            return "(no email)";
        }
        String local = email.substring(0, email.indexOf('@'));
        return local.substring(0, Math.min(2, local.length())) + "•••" + email.substring(email.indexOf('@'));
    }
}
