package com.vignesh.eventticketingsystem.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAudienceValidationTest {

    private static final String ISSUER = "https://issuer.example/realms/event-ticketing";
    private static final String AUDIENCE = "event-ticketing-api";

    @Test
    void correctAudienceIsAccepted() {
        assertThat(validate(jwt(ISSUER, List.of(AUDIENCE), Instant.now().plusSeconds(60))))
                .isEmpty();
    }

    @Test
    void wrongAudienceIsRejected() {
        assertThat(validate(jwt(ISSUER, List.of("another-api"), Instant.now().plusSeconds(60))))
                .isNotEmpty();
    }

    @Test
    void missingAudienceIsRejected() {
        assertThat(validate(jwt(ISSUER, null, Instant.now().plusSeconds(60))))
                .isNotEmpty();
    }

    @Test
    void correctAudienceWithInvalidIssuerIsRejected() {
        assertThat(validate(jwt("https://wrong-issuer.example/", List.of(AUDIENCE), Instant.now().plusSeconds(60))))
                .isNotEmpty();
    }

    @Test
    void correctAudienceWithExpiredTokenIsRejected() {
        assertThat(validate(jwt(ISSUER, List.of(AUDIENCE), Instant.now().minusSeconds(60))))
                .isNotEmpty();
    }

    @Test
    void realmRolesStillMapToSpringAuthorities() {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .claim("realm_access", Map.of("roles", List.of("USER", "ADMIN")))
                .build();

        Collection<GrantedAuthority> authorities = new SecurityConfig()
                .jwtAuthenticationConverter()
                .convert(jwt)
                .getAuthorities();

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .contains("ROLE_USER", "ROLE_ADMIN");
    }

    private Collection<?> validate(Jwt jwt) {
        return SecurityConfig.jwtValidator(ISSUER, AUDIENCE)
                .validate(jwt)
                .getErrors();
    }

    private Jwt jwt(String issuer, List<String> audience, Instant expiresAt) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer(issuer)
                .issuedAt(Instant.now().minusSeconds(120))
                .expiresAt(expiresAt);
        if (audience != null) {
            builder.audience(audience);
        }
        return builder.build();
    }
}
