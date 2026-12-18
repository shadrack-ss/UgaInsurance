package ug.ugainsurance.shared.security;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** The signed-in client or staff member of the current request, from its token. */
@Component
public class CurrentActor {

    public Optional<Actor> current() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof ActorAuthentication auth) {
            return Optional.ofNullable(auth.actor());
        }
        return Optional.empty();
    }

    /** The signed-in actor; a request without one never reaches code that calls this. */
    public Actor require() {
        return current().orElseThrow(() -> new IllegalStateException("No signed-in actor for this request"));
    }
}
