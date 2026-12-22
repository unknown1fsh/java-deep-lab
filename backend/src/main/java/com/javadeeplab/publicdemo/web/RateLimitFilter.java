package com.javadeeplab.publicdemo.web;

import java.io.IOException;
import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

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
 * <p>Each budget has its own counter map, so a flood of fresh session ids can never affect the login budget. The IP
 * budget is checked first: a client over it is rejected before any session or login counter is created for it.
 * Paths are matched decoded and without the context path, like Spring MVC maps them, so an encoded spelling of the
 * same endpoint is counted too.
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
    private static final String SESSION_PARAMETER = "session";
    private static final int MAX_SESSION_KEY_LENGTH = 64;
    private static final UrlPathHelper PATHS = new UrlPathHelper();

    private final PublicDemoProperties.RateLimit limits;
    private final FixedWindowRateLimiter perIp;
    private final FixedWindowRateLimiter perSession;
    private final FixedWindowRateLimiter loginPerIp;
    private final ProblemResponseWriter problems;

    public RateLimitFilter(PublicDemoProperties properties, ProblemResponseWriter problems) {
        this.limits = properties.rateLimit();
        Clock clock = Clock.systemUTC();
        this.perIp = new FixedWindowRateLimiter(limits.window(), limits.maxTrackedClients(), clock);
        this.perSession = new FixedWindowRateLimiter(limits.window(), limits.maxTrackedClients(), clock);
        this.loginPerIp = new FixedWindowRateLimiter(limits.window(), limits.maxTrackedClients(), clock);
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = path(request);
        return !path.startsWith("/api/") && !path.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = request.getRemoteAddr();
        FixedWindowRateLimiter.Decision decision = perIp.hit(ip, limits.perIp());
        if (decision.allowed()) {
            String session = session(request);
            if (session != null) {
                decision = perSession.hit(session, limits.perSession());
            }
        }
        if (decision.allowed() && "POST".equals(request.getMethod()) && LOGIN_PATH.equals(path(request))) {
            decision = loginPerIp.hit(ip, limits.loginPerIp());
        }
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        long seconds = Math.max(1, (decision.retryAfter().toMillis() + 999) / 1000);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        problems.write(
                request,
                response,
                ErrorCode.RATE_LIMITED,
                "Too many requests from this client. Try again in " + seconds + " seconds.");
    }

    /** The session the request acts for: the header, or the query parameter the SSE stream and export link use. */
    private static String session(HttpServletRequest request) {
        String session = request.getHeader(SESSION_HEADER);
        // Query parameter only for body-less methods: getParameter() would parse a form body before the size limit.
        if ((session == null || session.isBlank())
                && ("GET".equals(request.getMethod()) || "DELETE".equals(request.getMethod()))) {
            session = request.getParameter(SESSION_PARAMETER);
        }
        return session == null || session.isBlank() || session.length() > MAX_SESSION_KEY_LENGTH ? null : session;
    }

    private static String path(HttpServletRequest request) {
        return PATHS.getPathWithinApplication(request);
    }
}
