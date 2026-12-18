package ug.ugainsurance.shared.security;

import java.util.UUID;

/**
 * Who is making the request: a client, a staff member or the system (a scheduled job).
 *
 * @param type "client", "staff" or "system" — the same words the audit and event tables use
 * @param id   the client's or staff member's id; null for the system
 * @param role the staff role, e.g. "underwriter"; null for clients and the system
 */
public record Actor(String type, UUID id, String role) {

    public static final Actor SYSTEM = new Actor("system", null, null);

    public static Actor client(UUID id) {
        return new Actor("client", id, null);
    }

    public static Actor staff(UUID id, String role) {
        return new Actor("staff", id, role);
    }
}
