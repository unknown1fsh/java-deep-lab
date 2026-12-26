package com.javadeeplab.identity.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ObservationAuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.util.UrlPathHelper;

import com.javadeeplab.identity.config.IdentityProperties;

import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Stateless bearer-token security (docs/SECURITY_ARCHITECTURE.md).
 * <ul>
 *   <li>URL rules decide "must be authenticated"; fine-grained permissions use {@code @PreAuthorize}.</li>
 *   <li>CSRF is disabled because no cookie carries credentials: the browser never attaches the JWT automatically.
 *       If authentication moves to cookies, CSRF protection must come back.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    private static final UrlPathHelper PATH_HELPER = UrlPathHelper.defaultInstance;
    private static final List<String> BACKEND_PATHS = List.of("/api/", "/actuator", "/v3/", "/swagger-ui");

    @Bean
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            ProblemDetailSecurityHandlers problemHandlers,
            @Value("${lab.public-demo.enabled:false}") boolean publicDemo,
            @Value("${lab.security.content-security-policy:}") String contentSecurityPolicy)
            throws Exception {
        http.headers(headers -> {
            headers.referrerPolicy(referrer ->
                    referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
            headers.addHeaderWriter(
                    new StaticHeadersWriter("Permissions-Policy", "camera=(), microphone=(), geolocation=()"));
            if (!contentSecurityPolicy.isBlank()) {
                headers.contentSecurityPolicy(csp -> csp.policyDirectives(contentSecurityPolicy));
            }
        });
        http.csrf(csrf -> csrf.disable())
                .cors(cors -> {})
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    if (publicDemo) {
                        // Public demo (#38): data returns to its seed on a schedule; visitors cannot trigger resets.
                        auth.requestMatchers(HttpMethod.POST, "/api/v1/laboratories/*/reset")
                                .denyAll();
                    }
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/demo-login")
                            .permitAll()
                            .requestMatchers(
                                    "/api/v1/traces/**",
                                    "/api/v1/sources/**",
                                    "/api/v1/security/filter-chain",
                                    // Lab control channel (TE-05): runs are owned by the connection, not by a user.
                                    "/api/v1/lab-control",
                                    "/api/v1/runtime",
                                    // Java Core labs (JC-*): in-memory experiments, nothing stored, no user data.
                                    "/api/v1/labs/java-core/**",
                                    // Collections labs (CO-*): in-memory models, nothing stored, no user data.
                                    "/api/v1/labs/collections/**",
                                    // Modern Java labs (MJ-*): in-memory pipelines, nothing stored, no user data.
                                    "/api/v1/labs/modern-java/**",
                                    // JVM memory lab (JVM-01): an isolated child JVM, nothing stored, no user data.
                                    "/api/v1/labs/jvm/**",
                                    // Concurrency labs (CC-*): real worker threads, in-memory, nothing stored, no user
                                    // data.
                                    "/api/v1/labs/concurrency/**",
                                    // Spring Core labs (SC-*): read real application contexts, nothing stored, no user
                                    // data.
                                    "/api/v1/labs/spring-core/**",
                                    // Database labs (JPA-*): run against PostgreSQL in a rolled-back transaction,
                                    // nothing stored, no user data.
                                    "/api/v1/labs/database/**",
                                    // Security labs (SEC-*): self-contained lab_sec_* tables, no real credentials, no
                                    // user data.
                                    "/api/v1/labs/security/**")
                            .permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/v1/laboratories/**", "/api/v1/labs/scheduling/*")
                            .permitAll()
                            .requestMatchers(
                                    "/v3/api-docs/**",
                                    "/swagger-ui/**",
                                    "/swagger-ui.html",
                                    "/actuator/health/**",
                                    "/actuator/info",
                                    "/error")
                            .permitAll()
                            // The built frontend (SpaWebConfig): public pages and assets, never an API path.
                            .requestMatchers(SecurityConfig::isFrontendRequest)
                            .permitAll()
                            .anyRequest()
                            .authenticated();
                })
                .oauth2ResourceServer(
                        oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                                .authenticationEntryPoint(problemHandlers)
                                .accessDeniedHandler(problemHandlers))
                .exceptionHandling(exceptions ->
                        exceptions.authenticationEntryPoint(problemHandlers).accessDeniedHandler(problemHandlers));
        return http.build();
    }

    /** GET/HEAD outside the backend's own paths: static frontend files and client-side routes. */
    static boolean isFrontendRequest(HttpServletRequest request) {
        String method = request.getMethod();
        if (!HttpMethod.GET.matches(method) && !HttpMethod.HEAD.matches(method)) {
            return false;
        }
        String path = PATH_HELPER.getPathWithinApplication(request);
        return BACKEND_PATHS.stream().noneMatch(path::startsWith);
    }

    /** {bcrypt} by default; the prefix makes future algorithm migration (e.g. Argon2) possible. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * Used by the login endpoint. Wrapped in ObservationAuthenticationManager so the authentication step is
     * visible to the Learning Trace Engine like the rest of Spring Security.
     */
    @Bean
    AuthenticationManager authenticationManager(
            UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder,
            ObservationRegistry observationRegistry) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ObservationAuthenticationManager(observationRegistry, new ProviderManager(provider));
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(IdentityProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.corsAllowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "Accept",
                "Last-Event-ID",
                "X-Lab-Session",
                "X-Lab-Id",
                "X-Lab-Scenario",
                "If-Match",
                "If-None-Match"));
        config.setExposedHeaders(List.of("X-Trace-Id", "ETag", "Location"));
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
