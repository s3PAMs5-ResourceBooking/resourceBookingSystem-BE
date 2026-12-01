package pl.rbs.reservations.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import pl.rbs.reservations.config.AppProperties;

import java.util.Collection;
import java.util.List;

/**
 * Bezstanowy Resource Server: każde żądanie niesie token Bearer wydany przez Keycloak (ADR-002).
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, KeycloakJwtAuthenticationConverter converter) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                "/actuator/health/**", "/actuator/info").permitAll()
                        // wyszukiwarka i obłożenie wymagają zalogowania — muszą być przed regułą /api/resources/{id}
                        .requestMatchers(HttpMethod.GET, "/api/resources/available", "/api/resources/*/occupancy")
                        .authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/resource-types", "/api/resource-types/*",
                                "/api/resources", "/api/resources/*", "/api/resources/*/photos/*").permitAll()
                        // prywatny feed iCalendar chroniony losowym tokenem w adresie
                        .requestMatchers(HttpMethod.GET, "/api/calendar/*").permitAll()
                        .requestMatchers("/api/admin/**").hasRole(JwtUserInfo.ROLE_ADMIN)
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(ProblemJsonSecurityHandlers.authenticationEntryPoint())
                        .accessDeniedHandler(ProblemJsonSecurityHandlers.accessDeniedHandler()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(ProblemJsonSecurityHandlers.authenticationEntryPoint())
                        .accessDeniedHandler(ProblemJsonSecurityHandlers.accessDeniedHandler()));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(AppProperties properties) {
        AppProperties.Keycloak keycloak = properties.keycloak();
        String jwkSetUri = keycloak.jwkSetUri() != null && !keycloak.jwkSetUri().isBlank()
                ? keycloak.jwkSetUri()
                : keycloak.issuerUri() + "/protocol/openid-connect/certs";
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(tokenValidator(keycloak.issuerUri(), keycloak.audience()));
        return decoder;
    }

    /**
     * Walidacja: podpis (JWKS), czas ważności, wystawca oraz odbiorca {@code reservation-backend}.
     */
    static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, String audience) {
        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<Collection<String>>(
                JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience));
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), audienceValidator);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(properties.frontendUrl()));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "If-Match"));
        cors.setExposedHeaders(List.of("Location", "Content-Disposition"));
        cors.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
