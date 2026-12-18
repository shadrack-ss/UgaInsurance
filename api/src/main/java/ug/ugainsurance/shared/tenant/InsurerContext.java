package ug.ugainsurance.shared.tenant;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The insurer the current request works for (SDD 5.2.5). Set once per request by the
 * configuration module's filter; every query and every new row uses it.
 * Later, when sign-in exists, the insurer comes from the signed-in user's token instead.
 */
public final class InsurerContext {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private InsurerContext() {
    }

    /** The current insurer; fails if none is set (a programming error, not a client error). */
    public static UUID require() {
        UUID id = CURRENT.get();
        if (id == null) {
            throw new IllegalStateException("No insurer set for this request");
        }
        return id;
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    /** Runs {@code work} as the given insurer, e.g. in scheduled jobs that loop over insurers. */
    public static <T> T callAs(UUID insurerId, Supplier<T> work) {
        UUID previous = CURRENT.get();
        CURRENT.set(insurerId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static void set(UUID insurerId) {
        CURRENT.set(insurerId);
    }

    public static void clear() {
        CURRENT.remove();
    }
}
