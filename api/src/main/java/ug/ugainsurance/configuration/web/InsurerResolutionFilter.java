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

/**
 * Sets {@link InsurerContext} for every API request from the {@code X-Insurer} header (the
 * insurer's code), or from {@code ugainsurance.insurer.default-code} when the header is absent.
 * Health checks and API docs need no insurer.
 */
@Component
@Order(-50)  // after Spring Security (-100), before the Idempotency-Key filter (-40)
public class InsurerResolutionFilter extends OncePerRequestFilter {

    /**
     * The phone says which insurer it belongs to in this header (each insurer's app build sets its own code); the
     * filter checks it against the insurers table and sets the insurer for the whole request (SDD 5.2.5).
     */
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
        // A signed file link carries its insurer, so an <img> tag can open it without headers
        if (path.startsWith("/v1/files/") && path.endsWith("/content")) {
            return true;
        }
        // A provider callback names our payment reference, which carries the insurer
        if (path.startsWith("/v1/hooks/")) {
            return true;
        }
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
        InsurerDirectory.InsurerInfo insurer = directory.findByCode(code.trim()).orElse(null);
        if (insurer == null) {
            reject(response, "unknown_insurer", "No insurer is registered with that code");
            return;
        }
        InsurerDirectory.Module module = moduleFor(request.getRequestURI());
        if (module != null && !insurer.enabled(module)) {
            writeProblem(response, HttpStatus.FORBIDDEN, "module_disabled",
                    "This insurer has not switched on " + module.name().toLowerCase() + " yet", null);
            return;
        }
        InsurerContext.set(insurer.id());
        try {
            chain.doFilter(request, response);
        } finally {
            InsurerContext.clear();
        }
    }

    /**
     * Which module switch guards a path (SDD 6.3: "Claim can stay off while Learn and Apply are
     * piloted"). Paths not listed here, such as sign-in, are always open.
     */
    static InsurerDirectory.Module moduleFor(String path) {
        String p = path.startsWith("/v1/staff/") ? "/v1/" + path.substring("/v1/staff/".length()) : path;
        if (p.startsWith("/v1/claims")) {
            return InsurerDirectory.Module.CLAIM;
        }
        if (p.startsWith("/v1/applications") || p.startsWith("/v1/payments") || p.startsWith("/v1/policies")) {
            return InsurerDirectory.Module.APPLY;
        }
        if (p.startsWith("/v1/products") || p.startsWith("/v1/reading") || p.startsWith("/v1/versions")
                || p.startsWith("/v1/glossary")) {
            return InsurerDirectory.Module.LEARN;
        }
        return null;
    }

    private void reject(HttpServletResponse response, String code, String message) throws IOException {
        writeProblem(response, HttpStatus.BAD_REQUEST, code, message, HEADER);
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String code, String message, String field)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), Problems.of(status, code, message, field));
    }
}
