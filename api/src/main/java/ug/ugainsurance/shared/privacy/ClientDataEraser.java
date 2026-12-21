package ug.ugainsurance.shared.privacy;

import java.util.List;
import java.util.UUID;

/**
 * One module's part of a deletion request (FR-A-05, FR-S-13). Deletion removes only what the law allows: records
 * of policies, claims and payments are kept, and everything that is not needed to keep them is removed. Each
 * eraser says what it deleted and what it kept <em>and why</em>, in plain words, because the client gets a
 * letter built from exactly these lines.
 */
public interface ClientDataEraser {

    /** What was removed and what stayed, each with the reason, ready for the letter. */
    record Outcome(List<String> deleted, List<String> kept) {
    }

    /** True when this module holds a record the insurer must keep (a policy, a claim, a payment). */
    default boolean mustKeepRecords(UUID clientId) {
        return false;
    }

    /** Deletes what can go. {@code closeAccount} is true when nothing needs keeping, so the account itself is closed. */
    Outcome erase(UUID clientId, boolean closeAccount);
}
