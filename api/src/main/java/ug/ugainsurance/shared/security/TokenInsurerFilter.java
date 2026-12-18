package ug.ugainsurance.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.Problems;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

/**
 * A token is only good at the insurer that issued it: refuses a request whose X-Insurer differs
 * from the token's insurer (SDD 5.2.5). Runs after the insurer is resolved (-50) and before the
 * Idempotency-Key filter (-40).
 */
@Component
@Order(-45)
class TokenInsurerFilter extends OncePerRequestFilter {

    private final ObjectMapper json;

    TokenInsurerFilter(ObjectMapper json) {
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<UUID> requestInsurer = InsurerContext.current();
        if (SecurityContextHolder.getContext().getAuthentication() instanceof ActorAuthentication auth
                && auth.insurerId() != null && requestInsurer.isPresent()
                && !auth.insurerId().equals(requestInsurer.get())) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            json.writeValue(response.getOutputStream(), Problems.of(HttpStatus.FORBIDDEN, "insurer_mismatch",
                    "This sign-in belongs to a different insurer", "X-Insurer"));
            return;
        }
        chain.doFilter(request, response);
    }
}
