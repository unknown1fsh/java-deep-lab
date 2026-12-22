package com.javadeeplab.publicdemo.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;
import com.javadeeplab.publicdemo.service.FixedWindowRateLimiter;
import com.javadeeplab.shared.exception.ErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Per-client request budgets for the public demo: per IP, per lab session and, much tighter, per IP for password
 * logins. Runs before the trace filter, so a rejected request costs no trace memory. Only {@code /api/**} and
 * {@code /actuator/**} are counted; static frontend files are not.
 *
 * <p>The IP is {@link HttpServletRequest#getRemoteAddr()}. Behind a reverse proxy the profile sets
 * {@code server.forward-headers-strategy=native}, so Tomcat replaces it with the client address from
 * {@code X-Forwarded-For} sent by a trusted (internal) proxy.
 */
@Component
@ConditionalOnBooleanProperty("lab.public-demo.enabled")
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RateLimitFilter extends OncePerRequestFilter {

    static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String SESSION_HEADER = "X-Lab-Session";
    private static final int MAX_SESSION_KEY_LENGTH = 64;

    private final PublicDemoProperties.RateLimit limits;
    private final FixedWindowRateLimiter limiter;
    private final ProblemResponseWriter problems;

    public RateLimitFilter(PublicDemoProperties properties, ProblemResponseWriter problems) {
        this.limits = properties.rateLimit();
        this.limiter = new FixedWindowRateLimiter(limits.window(), limits.maxTrackedClients(), Clock.systemUTC());
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/") && !path.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Duration retryAfter = Duration.ZERO;
        for (Budget budget : budgets(request)) {
            FixedWindowRateLimiter.Decision decision = limiter.hit(budget.key(), budget.limit());
            if (!decision.allowed() && decision.retryAfter().compareTo(retryAfter) > 0) {
                retryAfter = decision.retryAfter();
            }
        }
        if (retryAfter.isZero()) {
            chain.doFilter(request, response);
            return;
        }
        long seconds = Math.max(1, (retryAfter.toMillis() + 999) / 1000);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        problems.write(
                request,
                response,
                ErrorCode.RATE_LIMITED,
                "Too many requests from this client. Try again in " + seconds + " seconds.");
    }

    private List<Budget> budgets(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        List<Budget> budgets = new ArrayList<>(3);
        budgets.add(new Budget("ip:" + ip, limits.perIp()));
        String session = request.getHeader(SESSION_HEADER);
        if (session != null && !session.isBlank() && session.length() <= MAX_SESSION_KEY_LENGTH) {
            budgets.add(new Budget("session:" + session, limits.perSession()));
        }
        if ("POST".equals(request.getMethod()) && LOGIN_PATH.equals(request.getRequestURI())) {
            budgets.add(new Budget("login:" + ip, limits.loginPerIp()));
        }
        return budgets;
    }

    private record Budget(String key, int limit) {}
}
