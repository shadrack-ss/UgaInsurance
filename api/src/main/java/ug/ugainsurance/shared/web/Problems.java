package ug.ugainsurance.shared.web;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/**
 * Builds error bodies. Every error is an RFC 9457 problem with three extra properties, so the
 * body also matches SDD 3.4.3: {@code code}, {@code message} and {@code field}.
 *
 * <pre>
 * { "status": 422, "title": "Unprocessable Content", "detail": "This policy is not active on the incident date",
 *   "code": "policy_inactive", "message": "This policy is not active on the incident date", "field": "incidentAt" }
 * </pre>
 */
public final class Problems {

    private Problems() {
    }

    public static ProblemDetail of(HttpStatusCode status, String code, String message, String field) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setProperty("code", code);
        problem.setProperty("message", message);
        problem.setProperty("field", field);
        return problem;
    }
}
