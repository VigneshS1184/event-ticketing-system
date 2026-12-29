
package com.vignesh.eventticketingsystem.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.Map;
import java.util.Collections;

@Configuration
public class SecurityConfig {

    @Bean
    @Profile("!test")
    public JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
            @Value("${app.security.jwt.audience:event-ticketing-api}") String expectedAudience,
            @Value("${app.security.jwt.jwk-set-uri}") String jwkSetUri) {

        // Retrieve signing keys from the configured JWK endpoint.
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withJwkSetUri(jwkSetUri)
                .build();

        // Continue validating issuer, token timestamps and audience.
        decoder.setJwtValidator(jwtValidator(issuerUri, expectedAudience));

        return decoder;
    }

    static OAuth2TokenValidator<Jwt> jwtValidator(
            String issuerUri, String expectedAudience) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuerUri),
                new JwtAudienceValidator(expectedAudience));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                // Disable CSRF for this stateless JWT-based REST API
                .csrf(csrf -> csrf.disable())

                // Define endpoint authorization rules
                .authorizeHttpRequests(auth -> auth

                        // Swagger UI and OpenAPI documentation are public
                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**"
                        ).permitAll()

                        // Anyone can browse events
                        .requestMatchers(
                                org.springframework.http.HttpMethod.GET,
                                "/events",
                                "/events/**"
                        ).permitAll()

                        // Only ADMIN can create events
                        .requestMatchers(
                                org.springframework.http.HttpMethod.POST,
                                "/events"
                        ).hasRole("ADMIN")

                        // Only ADMIN can update events
                        .requestMatchers(
                                org.springframework.http.HttpMethod.PUT,
                                "/events/**"
                        ).hasRole("ADMIN")

                        // Only ADMIN can delete events
                        .requestMatchers(
                                org.springframework.http.HttpMethod.DELETE,
                                "/events/**"
                        ).hasRole("ADMIN")

                        // Authenticated users can access only their own profile endpoints
                        .requestMatchers(
                                org.springframework.http.HttpMethod.GET,
                                "/users/me"
                        ).authenticated()
                        .requestMatchers(
                                org.springframework.http.HttpMethod.PUT,
                                "/users/me"
                        ).authenticated()

                        // User administration is restricted to realm ADMIN users
                        .requestMatchers(
                                org.springframework.http.HttpMethod.GET,
                                "/users",
                                "/users/{id}"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                org.springframework.http.HttpMethod.PUT,
                                "/users/{id}"
                        ).hasRole("ADMIN")
                        .requestMatchers(
                                org.springframework.http.HttpMethod.DELETE,
                                "/users/{id}"
                        ).hasRole("ADMIN")

                        // All remaining endpoints require authentication
                        .anyRequest().authenticated()
                )

                // Configure Keycloak JWT authentication
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt ->
                                jwt.jwtAuthenticationConverter(
                                        jwtAuthenticationConverter()
                                )
                        )
                );

        return http.build();
    }

    @Bean
    public Converter<Jwt, ? extends AbstractAuthenticationToken>
            jwtAuthenticationConverter() {

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(jwt -> {

            // Read Keycloak realm roles from the JWT
            Map<String, Object> realmAccess =
                    jwt.getClaim("realm_access");

            // Return no authorities if realm_access is missing
            if (realmAccess == null) {
                return Collections.emptyList();
            }

            // Extract the roles safely
            Object rolesClaim = realmAccess.get("roles");

            if (!(rolesClaim instanceof Collection<?> roles)) {
                return Collections.emptyList();
            }

            // Convert USER into ROLE_USER and ADMIN into ROLE_ADMIN
            return roles.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .map(role ->
                            (GrantedAuthority) () -> "ROLE_" + role)
                    .toList();
        });

        return converter;
    }
}
