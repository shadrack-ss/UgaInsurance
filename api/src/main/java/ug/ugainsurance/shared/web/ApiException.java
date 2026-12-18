package ug.ugainsurance.shared.web;

import org.springframework.http.HttpStatus;

/**
 * A failure the client should see, in the shape of SDD 3.4.3: a machine-readable code,
 * a plain message and, when one input is at fault, the field.
 *
 * <pre>throw ApiException.unprocessable("policy_inactive", "This policy is not active on the incident date", "incidentAt");</pre>
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String field;

    public ApiException(HttpStatus status, String code, String message, String field) {
        super(message);
        this.status = status;
        this.code = code;
        this.field = field;
    }

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    public static ApiException badRequest(String code, String message, String field) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message, field);
    }

    public static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    public static ApiException unprocessable(String code, String message, String field) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, code, message, field);
    }

    public static ApiException forbidden(String code, String message) {
        return new ApiException(HttpStatus.FORBIDDEN, code, message);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getField() {
        return field;
    }
}
