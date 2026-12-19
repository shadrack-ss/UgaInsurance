package ug.ugainsurance.shared.idempotency;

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
 * Stores Idempotency-Key rows with their responses (SDD 3.5, NFR-R-01). The filter writes the
 * key and the response in the same transaction as the record the request creates, so either
 * both are saved or neither is. The unique (owner, key) constraint makes a concurrent copy of
 * the same request wait for the first and then see its stored response.
 */
@Service
public class IdempotencyStore {

    /** What a key already on file means for a new request. */
    public sealed interface Outcome {
        /** Not seen before: run the request. */
        record Fresh() implements Outcome {
        }

        /** Seen before with the same body: send this response again. */
        record Replay(int status, Map<String, Object> body) implements Outcome {
        }

        /** A row with no response yet (only possible for rows written before this design). */
        record InProgress() implements Outcome {
        }

        /** Seen before with a different body: the client reused a key by mistake. */
        record Mismatch() implements Outcome {
        }
    }

    private final IdempotencyKeyRepository keys;
    private final TransactionTemplate separate;

    public IdempotencyStore(IdempotencyKeyRepository keys, PlatformTransactionManager txManager) {
        this.keys = keys;
        this.separate = new TransactionTemplate(txManager);
        this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Outcome lookup(Actor owner, String key, String requestHash) {
        return Optional.ofNullable(separate.execute(s -> keys.findByOwnerTypeAndOwnerIdAndKey(owner.type(), owner.id(), key)
                .<Outcome>map(existing -> {
                    if (!existing.getRequestHash().equals(requestHash)) {
                        return new Outcome.Mismatch();
                    }
                    if (existing.getResponseStatus() == null) {
                        return new Outcome.InProgress();
                    }
                    return new Outcome.Replay(existing.getResponseStatus(), existing.getResponseBody());
                })
                .orElse(null))).orElseGet(Outcome.Fresh::new);
    }

    /** Inserts the key in the caller's transaction; blocks while a copy of the request is running. */
    public UUID insert(UUID insurerId, Actor owner, String key, String requestHash) {
        IdempotencyKey row = new IdempotencyKey();
        row.setInsurerId(insurerId);
        row.setOwnerType(owner.type());
        row.setOwnerId(owner.id());
        row.setKey(key);
        row.setRequestHash(requestHash);
        return keys.saveAndFlush(row).getId();
    }

    /** Saves the response in the caller's transaction, next to the record it created. */
    public void complete(UUID id, int status, Map<String, Object> body) {
        keys.findById(id).ifPresent(row -> {
            row.setResponseStatus(status);
            row.setResponseBody(body);
            keys.flush();
        });
    }

    /** For a refused request whose own transaction rolled back: keep the answer, nothing else. */
    public void storeAlone(UUID insurerId, Actor owner, String key, String requestHash, int status, Map<String, Object> body) {
        separate.executeWithoutResult(s -> {
            UUID id = insert(insurerId, owner, key, requestHash);
            complete(id, status, body);
        });
    }

    public int deleteExpired() {
        return Optional.ofNullable(separate.execute(s -> keys.deleteExpired(OffsetDateTime.now()))).orElse(0);
    }
}
