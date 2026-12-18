package ug.ugainsurance.shared.web;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Map;

/**
 * Turns every exception into the one error shape ({@link Problems}). Unexpected errors are
 * logged and answered with a generic message, so no internal detail reaches the client.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApi(ApiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(Problems.of(ex.getStatus(), ex.getCode(), ex.getMessage(), ex.getField()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraint(ConstraintViolationException ex) {
        var first = ex.getConstraintViolations().stream().findFirst();
        String field = first.map(v -> lastNode(v.getPropertyPath().toString())).orElse(null);
        String message = first.map(v -> v.getMessage()).orElse("The request is not valid");
        return ResponseEntity.badRequest()
                .body(Problems.of(HttpStatus.BAD_REQUEST, "validation_failed", message, field));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("Unhandled error", ex);
        return ResponseEntity.internalServerError()
                .body(Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error",
                        "Something went wrong on our side. Please try again.", null));
    }

    /** {@code @Valid} request bodies: the first failing field, plus the full list. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = ex.getBindingResult().getFieldErrors();
        String field = errors.isEmpty() ? null : errors.getFirst().getField();
        String message = errors.isEmpty() ? "The request is not valid" : errors.getFirst().getDefaultMessage();
        ProblemDetail problem = Problems.of(status, "validation_failed", message, field);
        List<Map<String, String>> all = errors.stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage())))
                .toList();
        problem.setProperty("errors", all);
        return ResponseEntity.status(status).body(problem);
    }

    /** Spring's own errors (404, 405, bad JSON…) get a code and message too. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            String message = problem.getDetail() != null ? problem.getDetail() : problem.getTitle();
            problem.setProperty("code", codeFor(status));
            problem.setProperty("message", message);
            problem.setProperty("field", null);
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static String codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "bad_request";
            case 401 -> "unauthenticated";
            case 403 -> "forbidden";
            case 404 -> "not_found";
            case 405 -> "method_not_allowed";
            case 406, 415 -> "unsupported_media_type";
            default -> status.is5xxServerError() ? "internal_error" : "request_failed";
        };
    }

    private static String lastNode(String path) {
        int dot = path.lastIndexOf('.');
        return dot >= 0 ? path.substring(dot + 1) : path;
    }
}
