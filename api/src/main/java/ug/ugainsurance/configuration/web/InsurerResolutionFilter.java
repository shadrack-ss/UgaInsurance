package ug.ugainsurance.configuration.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.configuration.InsurerDirectory;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.Problems;

import java.io.IOException;
import java.util.UUID;

/**
 * Sets {@link InsurerContext} for every API request from the {@code X-Insurer} header (the
 * insurer's code), or from {@code ugainsurance.insurer.default-code} when the header is absent.
 * Health checks and API docs need no insurer.
 */
@Component
@Order(-50)  // after Spring Security (-100), before the Idempotency-Key filter (-40)
public class InsurerResolutionFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Insurer";

    private final InsurerDirectory directory;
    private final ObjectMapper json;
    private final String defaultCode;

    public InsurerResolutionFilter(InsurerDirectory directory, ObjectMapper json,
            @Value("${ugainsurance.insurer.default-code:}") String defaultCode) {
        this.directory = directory;
        this.json = json;
        this.defaultCode = defaultCode;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String code = request.getHeader(HEADER);
        if (code == null || code.isBlank()) {
            code = defaultCode;
        }
        if (code == null || code.isBlank()) {
            reject(response, "insurer_required", "Send the insurer's code in the X-Insurer header");
            return;
        }
        UUID insurerId = directory.findIdByCode(code.trim()).orElse(null);
        if (insurerId == null) {
            reject(response, "unknown_insurer", "No insurer is registered with that code");
            return;
        }
        InsurerContext.set(insurerId);
        try {
            chain.doFilter(request, response);
        } finally {
            InsurerContext.clear();
        }
    }

    private void reject(HttpServletResponse response, String code, String message) throws IOException {
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), Problems.of(HttpStatus.BAD_REQUEST, code, message, HEADER));
    }
}
