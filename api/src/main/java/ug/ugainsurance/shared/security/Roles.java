package ug.ugainsurance.shared.security;

import ug.ugainsurance.shared.web.ApiException;

import java.util.Set;

/** Role checks for staff actions (SDD 5.2.2). The role comes from staff_users, not from the token. */
public final class Roles {

    public static final String UNDERWRITER = "underwriter";
    public static final String CLAIMS_OFFICER = "claims_officer";
    public static final String CLAIMS_MANAGER = "claims_manager";
    public static final String CONTENT_EDITOR = "content_editor";
    public static final String COMPLIANCE_OFFICER = "compliance_officer";
    public static final String FINANCE_OFFICER = "finance_officer";
    public static final String ADMINISTRATOR = "administrator";

    private Roles() {
    }

    /** Throws a 403 unless the actor is staff with one of the roles. */
    public static void require(Actor actor, String... roles) {
        if (actor == null || !"staff".equals(actor.type()) || !Set.of(roles).contains(actor.role())) {
            throw ApiException.forbidden("role_not_allowed", "Your role cannot do this");
        }
    }

    public static boolean has(Actor actor, String... roles) {
        return actor != null && "staff".equals(actor.type()) && Set.of(roles).contains(actor.role());
    }
}
