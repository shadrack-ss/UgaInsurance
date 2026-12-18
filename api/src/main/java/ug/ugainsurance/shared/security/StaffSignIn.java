package ug.ugainsurance.shared.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Set;

/**
 * Implemented by the staff module: which identity providers staff tokens may come from, and
 * whether a valid token belongs to someone allowed in (SRS FR-S-19). Declared here so the
 * security setup does not depend on the staff module.
 */
public interface StaffSignIn {

    /** Issuer addresses configured by the insurers (insurers.settings.staffSignIn.issuer). */
    Set<String> trustedIssuers();

    /** The audience a staff token must carry for this issuer, e.g. "ugainsurance-api". */
    String audienceFor(String issuer);

    /** Turns a verified staff token into an authentication, allowed or refused. */
    ActorAuthentication authenticate(Jwt token);
}
