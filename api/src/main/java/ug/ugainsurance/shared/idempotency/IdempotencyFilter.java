package ug.ugainsurance.shared.idempotency;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.CurrentActor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.Problems;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Makes POST requests that carry an {@code Idempotency-Key} header safe to repeat (SDD 3.4, 3.5):
 * a retried request after a dropped connection returns the first response instead of creating
 * a second claim, application or payment (NFR-R-01).
 *
 * <ul>
 *   <li>First time: the request runs and its response is stored for 24 hours.</li>
 *   <li>Same key, same body, finished: the stored response is returned with
 *       {@code Idempotency-Replayed: true}.</li>
 *   <li>Same key, same body, still running: 409 {@code request_in_progress}.</li>
 *   <li>Same key, different body: 422 {@code idempotency_key_reused}.</li>
 *   <li>A 5xx response is not stored, so the client can retry.</li>
 * </ul>
 * Keys belong to the signed-in actor; anonymous requests are passed through unchanged.
 * Runs after the security filters (order -100) and the insurer filter (-50).
 */
@Component
@Order(-40)
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotency-Replayed";
    private static final int MAX_KEY_LENGTH = 100;

    private final IdempotencyStore store;
    private final CurrentActor currentActor;
    private final ObjectMapper json;

    public IdempotencyFilter(IdempotencyStore store, CurrentActor currentActor, ObjectMapper json) {
        this.store = store;
        this.currentActor = currentActor;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || request.getHeader(HEADER) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<Actor> actor = currentActor.current().filter(a -> a.id() != null);
        Optional<UUID> insurer = InsurerContext.current();
        if (actor.isEmpty() || insurer.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        String key = request.getHeader(HEADER).trim();
        if (key.isEmpty() || key.length() > MAX_KEY_LENGTH) {
            writeProblem(response, HttpStatus.BAD_REQUEST, "invalid_idempotency_key",
                    "The Idempotency-Key must be 1 to " + MAX_KEY_LENGTH + " characters");
            return;
        }

        CachedBodyRequest cached = new CachedBodyRequest(request);
        String hash = sha256(request.getMethod(), request.getRequestURI(), cached.body());

        switch (store.reserve(insurer.get(), actor.get(), key, hash)) {
            case IdempotencyStore.Outcome.Replay(int status, Map<String, Object> body) -> replay(response, status, body);
            case IdempotencyStore.Outcome.InProgress() -> writeProblem(response, HttpStatus.CONFLICT,
                    "request_in_progress", "This request is still being processed. Try again in a moment.");
            case IdempotencyStore.Outcome.Mismatch() -> writeProblem(response, HttpStatus.UNPROCESSABLE_CONTENT,
                    "idempotency_key_reused", "This Idempotency-Key was already used for a different request");
            case IdempotencyStore.Outcome.Reserved(UUID reservationId) -> run(cached, response, chain, reservationId);
        }
    }

    private void run(CachedBodyRequest request, HttpServletResponse response, FilterChain chain, UUID reservationId)
            throws ServletException, IOException {
        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        boolean stored = false;
        try {
            chain.doFilter(request, wrapped);
            int status = wrapped.getStatus();
            if (status < 500) {
                store.complete(reservationId, status, parse(wrapped.getContentAsByteArray()));
                stored = true;
            }
        } finally {
            if (!stored) {
                store.release(reservationId);
            }
            wrapped.copyBodyToResponse();
        }
    }

    private void replay(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setHeader(REPLAYED_HEADER, "true");
        if (body != null) {
            response.setContentType(status >= 400 ? MediaType.APPLICATION_PROBLEM_JSON_VALUE : MediaType.APPLICATION_JSON_VALUE);
            json.writeValue(response.getOutputStream(), body);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(byte[] body) {
        if (body.length == 0) {
            return null;
        }
        try {
            Object value = json.readValue(body, Object.class);
            return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of("value", value);
        } catch (JacksonException notJson) {
            return Map.of("raw", new String(body, StandardCharsets.UTF_8));
        }
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), Problems.of(status, code, message, HEADER));
    }

    private static String sha256(String method, String uri, byte[] body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((method + " " + uri + "\n").getBytes(StandardCharsets.UTF_8));
            digest.update(body);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
