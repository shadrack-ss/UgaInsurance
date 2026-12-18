package ug.ugainsurance.shared.security;

import java.util.Optional;

/**
 * Gives the signed-in actor of the current request. Until sign-in is built (Day 2) the only
 * implementation returns empty; the security setup then provides the real one from the token.
 */
public interface CurrentActor {

    Optional<Actor> current();
}
