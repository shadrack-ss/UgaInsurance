package ug.ugainsurance.staff;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.configuration.InsurerDirectory;
import ug.ugainsurance.configuration.InsurerDirectory.StaffSignInSettings;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

/**
 * How the insurer's staff sign in (FR-S-19, SDD 6.6): the provider, the work-email domain, the issuer, the audience, the
 * dashboard's client ID and whether a second factor is required. A wrong value locks every member of staff out, so a
 * change is only a request until a <b>second administrator</b> agrees, and it is refused outright if the new domain
 * would not let the person asking sign in again.
 *
 * <p>The issuer must be an https address, apart from localhost for development, because tokens are trusted by their issuer.
 */
@Service
@Transactional
public class SignInSettings implements ApprovalHandler {

    static final String ACTION = "staff_signin_change";
    static final Set<String> PROVIDERS = Set.of("google_workspace", "microsoft_entra", "oidc");
    private static final Pattern DOMAIN = Pattern.compile("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$");
    private static final Pattern ISSUER = Pattern.compile("^(https://[^\\s/]+(/[^\\s]*)?|http://localhost(:\\d+)?(/[^\\s]*)?)$");

    public record Input(String provider, String domain, String issuer, String audience, String clientId, Boolean requireSecondFactor,
                        String reason) {
    }

    public record View(StaffSignInSettings current, List<StaffAdmin.Pending> pending) {
    }

    private final InsurerDirectory insurers;
    private final StaffUserRepository staff;
    private final Approvals approvals;
    private final AuditLog audit;
    private final ObjectMapper json;

    SignInSettings(InsurerDirectory insurers, StaffUserRepository staff, @Lazy Approvals approvals, AuditLog audit, ObjectMapper json) {
        this.insurers = insurers;
        this.staff = staff;
        this.approvals = approvals;
        this.audit = audit;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public View current(Actor actor) {
        Roles.require(actor, StaffAdmin.ROLES);
        UUID insurer = InsurerContext.require();
        StaffSignInSettings now = insurers.findById(insurer).flatMap(i -> i.staffSignIn()).orElse(null);
        List<StaffAdmin.Pending> pending = approvals.pendingOn("insurers", List.of(insurer)).stream()
                .filter(r -> ACTION.equals(r.action())).map(r -> new StaffAdmin.Pending(r.id(), r.action(), title(r), r.requestedBy())).toList();
        return new View(now, pending);
    }

    public ApprovalRequest request(Actor actor, Input in) {
        Roles.require(actor, StaffAdmin.ROLES);
        Map<String, Object> next = checked(in);
        String email = staff.findById(actor.id()).map(s -> s.getEmail().toLowerCase()).orElse("");
        if (!email.endsWith("@" + next.get("domain"))) {
            throw ApiException.badRequest("would_lock_you_out", "The new domain must be the one your own work email is in, so you can still sign in", "domain");
        }
        UUID insurer = InsurerContext.require();
        return approvals.request(actor, ACTION, "insurers", insurer, null, in.reason(), json.writeValueAsString(next));
    }

    // ---- approval handler ----

    @Override
    public String action() {
        return ACTION;
    }

    @Override
    public Set<String> approverRoles() {
        return Set.of(Roles.ADMINISTRATOR);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "A wrong setting locks every member of staff out";
    }

    @Override
    public String title(ApprovalRequest request) {
        return "Change how staff sign in";
    }

    @Override
    public String detail(ApprovalRequest request) {
        Map<String, Object> next = read(request.payload());
        StaffSignInSettings now = insurers.findById(request.entityId()).flatMap(i -> i.staffSignIn()).orElse(null);
        List<String> parts = new java.util.ArrayList<>();
        diff(parts, "Provider", now == null ? null : now.provider(), (String) next.get("provider"));
        diff(parts, "Domain", now == null ? null : now.domain(), (String) next.get("domain"));
        diff(parts, "Issuer", now == null ? null : now.issuer(), (String) next.get("issuer"));
        diff(parts, "Audience", now == null ? null : now.audience(), (String) next.get("audience"));
        diff(parts, "Client ID", now == null ? null : now.clientId(), (String) next.get("clientId"));
        diff(parts, "Second factor required", now == null ? null : String.valueOf(now.requireSecondFactor()), String.valueOf(next.get("requireSecondFactor")));
        return parts.isEmpty() ? "No visible change" : String.join(" · ", parts);
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        Map<String, Object> next = read(request.payload());
        insurers.saveStaffSignIn(request.entityId(), next);
        audit.record(approver, "staff_signin_changed", "insurers", request.entityId(), Map.of("provider", String.valueOf(next.get("provider")),
                "domain", String.valueOf(next.get("domain"))));
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        // Nothing changes: staff keep signing in as before
    }

    // ---- internals ----

    private Map<String, Object> checked(Input in) {
        if (in == null) {
            throw ApiException.badRequest("invalid_settings", "Give the new settings", "provider");
        }
        String provider = in.provider() == null ? "" : in.provider().trim();
        if (!PROVIDERS.contains(provider)) {
            throw ApiException.badRequest("invalid_provider", "Choose google_workspace, microsoft_entra or oidc", "provider");
        }
        String domain = in.domain() == null ? "" : in.domain().trim().toLowerCase();
        if (!DOMAIN.matcher(domain).matches()) {
            throw ApiException.badRequest("invalid_domain", "Give the work-email domain, like insurer.co.ug", "domain");
        }
        String issuer = in.issuer() == null ? "" : in.issuer().trim();
        if (!ISSUER.matcher(issuer).matches()) {
            throw ApiException.badRequest("invalid_issuer", "The issuer must be an https address (http only for localhost)", "issuer");
        }
        String audience = in.audience() == null || in.audience().isBlank() ? "ugainsurance-api" : in.audience().trim();
        String clientId = in.clientId() == null ? "" : in.clientId().trim();
        if (clientId.isEmpty() || clientId.length() > 200) {
            throw ApiException.badRequest("invalid_client_id", "Give the dashboard's client ID at the provider", "clientId");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("provider", provider);
        m.put("domain", domain);
        m.put("issuer", issuer);
        m.put("audience", audience);
        m.put("clientId", clientId);
        m.put("requireSecondFactor", !Boolean.FALSE.equals(in.requireSecondFactor()));
        return m;
    }

    private Map<String, Object> read(String payload) {
        return json.readValue(payload, new TypeReference<Map<String, Object>>() { });
    }

    private static void diff(List<String> parts, String label, String before, String after) {
        if (!java.util.Objects.equals(before == null ? "" : before, after == null ? "" : after)) {
            parts.add(label + ": " + (before == null || before.isBlank() ? "(none)" : before) + " → " + (after == null || after.isBlank() ? "(none)" : after));
        }
    }
}
