package com.vignesh.eventticketingsystem.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {

        return new OpenAPI()
                // Define the API's title, description and version
                .info(new Info()
                        .title("Event Ticketing System API")
                        .description(
                                "REST API for event discovery, seat booking, " +
                                "payment verification and booking management. " +
                                "Protected endpoints use Keycloak JWT authentication."
                        )
                        .version("1.0.0")
                )
                // Register JWT Bearer authentication for protected endpoints
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        "bearerAuth",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")
                                )
                );
    }
}