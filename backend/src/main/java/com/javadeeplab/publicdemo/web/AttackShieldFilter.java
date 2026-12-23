package com.javadeeplab.publicdemo.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;
import com.javadeeplab.publicdemo.service.AttackShield;
import com.javadeeplab.shared.exception.ErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The outermost public-demo filter: it feeds every finished request to the {@link AttackShield} and, while the site
 * is protected, answers everything except the health check with {@code 503} and {@code Retry-After}: a maintenance
 * page for browsers, a problem for {@code /api/**}. It sits before the rate limiter, so it sees that filter's
 * {@code 429} answers, and a protected site spends nothing on rate-limit counters, security or traces.
 */
@Component
@ConditionalOnBooleanProperty("lab.public-demo.enabled")
@Order(Ordered.HIGHEST_PRECEDENCE + 4)
public class AttackShieldFilter extends OncePerRequestFilter {

    private static final String HEALTH_PATH = "/actuator/health";
    private static final UrlPathHelper PATHS = new UrlPathHelper();
    private static final String PAGE_CSP = "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'";

    private final boolean enabled;
    private final AttackShield shield;
    private final ProblemResponseWriter problems;
    private final byte[] maintenancePage;

    @Autowired
    public AttackShieldFilter(PublicDemoProperties properties, ProblemResponseWriter problems) {
        this(properties.shield().enabled(), new AttackShield(properties.shield(), Clock.systemUTC()), problems);
    }

    AttackShieldFilter(boolean enabled, AttackShield shield, ProblemResponseWriter problems) {
        this.enabled = enabled;
        this.shield = shield;
        this.problems = problems;
        this.maintenancePage = readPage();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = PATHS.getPathWithinApplication(request);
        return !enabled || path.equals(HEALTH_PATH) || path.startsWith(HEALTH_PATH + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = request.getRemoteAddr();
        Optional<Duration> protectedFor = shield.protectedFor();
        if (protectedFor.isPresent()) {
            shield.record(ip, HttpStatus.SERVICE_UNAVAILABLE.value(), false);
            reject(request, response, protectedFor.get());
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            boolean failedLogin = "POST".equals(request.getMethod())
                    && RateLimitFilter.LOGIN_PATH.equals(PATHS.getPathWithinApplication(request))
                    && response.getStatus() == HttpStatus.UNAUTHORIZED.value();
            shield.record(ip, response.getStatus(), failedLogin);
        }
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, Duration protectedFor)
            throws IOException {
        long seconds = Math.max(1, (protectedFor.toMillis() + 999) / 1000);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        if (PATHS.getPathWithinApplication(request).startsWith("/api/")) {
            problems.write(
                    request,
                    response,
                    ErrorCode.PROTECTION_MODE,
                    "The demo is protected for a few minutes because of unusual traffic. Try again in " + seconds
                            + " seconds.");
            return;
        }
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setContentType(MediaType.TEXT_HTML_VALUE + ";charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", PAGE_CSP);
        response.getOutputStream().write(maintenancePage);
    }

    private static byte[] readPage() {
        try (InputStream in = new ClassPathResource("publicdemo/maintenance.html").getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("publicdemo/maintenance.html is missing", e);
        }
    }
}
