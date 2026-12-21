package ug.ugainsurance.shared.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;
import ug.ugainsurance.shared.web.Problems;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The API as an OAuth2 resource server with two kinds of token (SDD 5.2.1):
 * client tokens the API issues itself ({@link ClientTokens}), and staff tokens from each
 * insurer's identity provider, checked by {@link StaffSignIn}. The issuer in the token picks
 * which. Client tokens never reach staff endpoints and staff tokens never reach client ones.
 */
@Configuration
@EnableWebSecurity
class SecurityConfig {

    private final ClientTokens clientTokens;
    private final ObjectProvider<StaffSignIn> staffSignIn;
    private final ObjectMapper json;
    private final Map<String, AuthenticationManager> managers = new ConcurrentHashMap<>();

    SecurityConfig(ClientTokens clientTokens, ObjectProvider<StaffSignIn> staffSignIn, ObjectMapper json) {
        this.clientTokens = clientTokens;
        this.staffSignIn = staffSignIn;
        this.json = json;
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        JwtIssuerAuthenticationManagerResolver resolver = new JwtIssuerAuthenticationManagerResolver(this::managerFor);
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                "/dev/**", "/error").permitAll()
                        .requestMatchers("/v1/auth/**", "/v1/privacy/notice").permitAll()
                        // Anyone can browse products and read cards without an account (FR-A-02)
                        .requestMatchers(HttpMethod.GET, "/v1/products", "/v1/products/**", "/v1/versions/**", "/v1/glossary").permitAll()
                        .requestMatchers(HttpMethod.POST, "/v1/reading/events", "/v1/reading/*/checks/*").permitAll()
                        // Signed, 15-minute file links; the signature is the permission (SDD 5.2.3 iv)
                        .requestMatchers(HttpMethod.GET, "/v1/files/*/content", "/v1/data-copies/*").permitAll()
                        // Provider callbacks carry their own HMAC signature, checked in the payments module
                        .requestMatchers(HttpMethod.POST, "/v1/hooks/mobile-money/*").permitAll()
                        .requestMatchers("/v1/staff/me").authenticated()
                        .requestMatchers("/v1/staff/**").hasAuthority(ActorAuthentication.STAFF)
                        .requestMatchers("/v1/**").hasAuthority(ActorAuthentication.CLIENT)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(rs -> rs
                        .authenticationManagerResolver(resolver)
                        .authenticationEntryPoint((req, res, ex) -> write(res, HttpStatus.UNAUTHORIZED, "sign_in_required",
                                "Sign in again to continue"))
                        .accessDeniedHandler((req, res, ex) -> denied(res)))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> write(res, HttpStatus.UNAUTHORIZED, "sign_in_required",
                                "Sign in to continue"))
                        .accessDeniedHandler((req, res, ex) -> denied(res)));
        return http.build();
    }

    /** One authentication manager per issuer, built on first use and kept. Null = not trusted. */
    private AuthenticationManager managerFor(String issuer) {
        if (ClientTokens.ISSUER.equals(issuer)) {
            return managers.computeIfAbsent(issuer, i -> clientManager());
        }
        StaffSignIn staff = staffSignIn.getIfAvailable();
        if (staff != null && staff.trustedIssuers().contains(issuer)) {
            return managers.computeIfAbsent(issuer, i -> staffManager(staff, i));
        }
        return null;
    }

    private AuthenticationManager clientManager() {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(clientTokens.accessTokenDecoder());
        provider.setJwtAuthenticationConverter(jwt -> ActorAuthentication.of(jwt,
                Actor.client(UUID.fromString(jwt.getSubject())), UUID.fromString(jwt.getClaimAsString("ins")),
                List.of(new SimpleGrantedAuthority(ActorAuthentication.CLIENT))));
        return provider::authenticate;
    }

    private AuthenticationManager staffManager(StaffSignIn staff, String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withIssuerLocation(issuer).build();
        String audience = staff.audienceFor(issuer);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                (Jwt jwt) -> jwt.getAudience() != null && jwt.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong audience", null))));
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
        provider.setJwtAuthenticationConverter(staff::authenticate);
        return provider::authenticate;
    }

    private void denied(HttpServletResponse res) throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof ActorAuthentication actor && actor.problem() != null) {
            write(res, HttpStatus.FORBIDDEN, actor.problem(), "Your organisation account is not set up for this dashboard");
        } else {
            write(res, HttpStatus.FORBIDDEN, "forbidden", "You do not have access to this");
        }
    }

    private void write(HttpServletResponse res, HttpStatus status, String code, String message) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(res.getOutputStream(), Problems.of(status, code, message, null));
    }
}
