package com.javadeeplab.shared.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * OpenAPI 3.1 metadata, JWT bearer scheme and API groups. Disabled in the prod profile
 * ({@code springdoc.api-docs.enabled=false}).
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    OpenAPI javaDeepLabOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("JAVA DEEP LAB API")
                        .version("v1")
                        .description("""
                                Interactive Java & Spring Engineering Academy.

                                1. `POST /api/v1/auth/login` ile token al (demo kullanıcılar README'de).
                                2. Sağ üstteki **Authorize** ile `accessToken` değerini gir.
                                3. İsteğe `X-Lab-Session` header'ı eklemezsen trace'ler `anonymous` kanalına düşer;
                                   frontend'de 'Tüm istekleri izle' modunda görünür.

                                Hatalar RFC 9457 `application/problem+json` formatındadır.""")
                        .contact(new Contact().name("JAVA DEEP LAB"))
                        .license(new License().name("Educational use")))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER_SCHEME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("POST /api/v1/auth/login yanıtındaki accessToken")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }

    @Bean
    GroupedOpenApi domainApi() {
        return GroupedOpenApi.builder()
                .group("domain-api")
                .displayName("Domain API (E-Commerce)")
                .pathsToMatch("/api/v1/products/**", "/api/v1/categories/**")
                .build();
    }

    @Bean
    GroupedOpenApi identityApi() {
        return GroupedOpenApi.builder()
                .group("identity-api")
                .displayName("Identity & Security API")
                .pathsToMatch("/api/v1/auth/**", "/api/v1/security/**")
                .build();
    }

    @Bean
    GroupedOpenApi laboratoryApi() {
        return GroupedOpenApi.builder()
                .group("laboratory-api")
                .displayName("Laboratory API")
                .pathsToMatch("/api/v1/laboratories/**", "/api/v1/sources/**")
                .build();
    }

    @Bean
    GroupedOpenApi traceApi() {
        return GroupedOpenApi.builder()
                .group("trace-api")
                .displayName("Learning Trace Engine API")
                .pathsToMatch("/api/v1/traces/**")
                .build();
    }
}
