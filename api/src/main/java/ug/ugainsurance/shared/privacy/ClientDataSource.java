package ug.ugainsurance.shared.privacy;

import java.util.UUID;

/**
 * One module's part of a client's copy of their data (FR-A-05, FR-S-13). Privacy asks every source, so a new
 * module that keeps personal data adds a source and the copy includes it without privacy changing. The
 * insurer is already set in the context. A source returns plain maps and lists the copy can write as JSON, and
 * includes health data: the copy goes to the client, never to the officer handling the request.
 */
public interface ClientDataSource {

    /** The heading in the copy, in the client's words: "Your policies", not "policies". */
    String section();

    Object collect(UUID clientId);
}
