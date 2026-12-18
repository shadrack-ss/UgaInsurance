package ug.ugainsurance.shared.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * A request signed in with a valid token. For a client or a linked staff member it carries the
 * {@link Actor} and their insurer. A staff token that is valid but not allowed in (wrong domain,
 * not linked, removed) is still authenticated, with no authorities and a {@code problem} code,
 * so the dashboard can show "No access yet" instead of a sign-in loop.
 */
public final class ActorAuthentication extends AbstractAuthenticationToken {

    /** Every linked staff member has this authority; each also has ROLE_ plus the role in capitals. */
    public static final String STAFF = "STAFF";
    public static final String CLIENT = "CLIENT";

    private final Jwt token;
    private final Actor actor;
    private final UUID insurerId;
    private final String problem;

    private ActorAuthentication(Jwt token, Actor actor, UUID insurerId, String problem,
            Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.token = token;
        this.actor = actor;
        this.insurerId = insurerId;
        this.problem = problem;
        setAuthenticated(true);
    }

    public static ActorAuthentication of(Jwt token, Actor actor, UUID insurerId,
            Collection<? extends GrantedAuthority> authorities) {
        return new ActorAuthentication(token, actor, insurerId, null, authorities);
    }

    /** A valid staff token that may not use the dashboard; {@code problem} says why. */
    public static ActorAuthentication refused(Jwt token, UUID insurerId, String problem) {
        return new ActorAuthentication(token, null, insurerId, problem, List.of());
    }

    public Actor actor() {
        return actor;
    }

    public UUID insurerId() {
        return insurerId;
    }

    /** Why a staff sign-in was refused, e.g. "no_access" or "wrong_domain"; null when allowed. */
    public String problem() {
        return problem;
    }

    public Jwt token() {
        return token;
    }

    @Override
    public Object getCredentials() {
        return token;
    }

    @Override
    public Object getPrincipal() {
        return actor;
    }

    @Override
    public String getName() {
        return token.getSubject();
    }
}
