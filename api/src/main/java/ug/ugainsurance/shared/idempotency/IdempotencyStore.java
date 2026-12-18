package ug.ugainsurance.shared.idempotency;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ug.ugainsurance.shared.domain.IdempotencyKey;
import ug.ugainsurance.shared.security.Actor;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Stores Idempotency-Key reservations and their responses (SDD 3.5, NFR-R-01).
 *
 * A key is reserved before the request runs; the unique (owner, key) constraint means two
 * copies of the same request can never both run. When the request finishes, its response is
 * saved; a repeat gets that response back. Each step commits on its own.
 */
@Service
public class IdempotencyStore {

    /** What happened when a key was offered. */
    public sealed interface Outcome {
        /** First time: go ahead and run the request. */
        record Reserved(UUID reservationId) implements Outcome {
        }

        /** Seen before with the same body and finished: send this response again. */
        record Replay(int status, Map<String, Object> body) implements Outcome {
        }

        /** Seen before with the same body and still running. */
        record InProgress() implements Outcome {
        }

        /** Seen before with a different body: the client reused a key by mistake. */
        record Mismatch() implements Outcome {
        }
    }

    private final IdempotencyKeyRepository keys;
    private final TransactionTemplate tx;

    public IdempotencyStore(IdempotencyKeyRepository keys, PlatformTransactionManager txManager) {
        this.keys = keys;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Outcome reserve(UUID insurerId, Actor owner, String key, String requestHash) {
        try {
            UUID id = tx.execute(status -> {
                IdempotencyKey row = new IdempotencyKey();
                row.setInsurerId(insurerId);
                row.setOwnerType(owner.type());
                row.setOwnerId(owner.id());
                row.setKey(key);
                row.setRequestHash(requestHash);
                return keys.saveAndFlush(row).getId();
            });
            return new Outcome.Reserved(id);
        } catch (DataIntegrityViolationException alreadyThere) {
            return tx.execute(status -> keys.findByOwnerTypeAndOwnerIdAndKey(owner.type(), owner.id(), key)
                    .<Outcome>map(existing -> {
                        if (!existing.getRequestHash().equals(requestHash)) {
                            return new Outcome.Mismatch();
                        }
                        if (existing.getResponseStatus() == null) {
                            return new Outcome.InProgress();
                        }
                        return new Outcome.Replay(existing.getResponseStatus(), existing.getResponseBody());
                    })
                    // Deleted between our insert and our read (a failed first attempt): treat as in progress
                    .orElseGet(Outcome.InProgress::new));
        }
    }

    public void complete(UUID reservationId, int status, Map<String, Object> body) {
        tx.executeWithoutResult(s -> keys.findById(reservationId).ifPresent(row -> {
            row.setResponseStatus(status);
            row.setResponseBody(body);
        }));
    }

    /** The request failed on our side: free the key so the client's retry can run. */
    public void release(UUID reservationId) {
        tx.executeWithoutResult(s -> keys.deleteById(reservationId));
    }

    public int deleteExpired() {
        return Optional.ofNullable(tx.execute(s -> keys.deleteExpired(OffsetDateTime.now()))).orElse(0);
    }
}
