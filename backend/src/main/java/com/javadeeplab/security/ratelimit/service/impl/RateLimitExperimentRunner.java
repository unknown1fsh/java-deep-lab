package com.javadeeplab.security.ratelimit.service.impl;

import static com.javadeeplab.security.ratelimit.service.impl.LabUserDetailsService.USERNAME;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Calculation;
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Row;
import com.javadeeplab.security.ratelimit.model.RateLimitExperiment;
import com.javadeeplab.trace.service.TraceText;

final class RateLimitExperimentRunner {
    private static final String DEMO_PASSWORD = "correct-horse";
    private static final String WRONG_PASSWORD = "wrong-horse";
    private static final String AUTHENTICATED = "AUTHENTICATED";
    private static final String BAD_CREDENTIALS = "BadCredentialsException";

    Run run(RateLimitExperiment experiment) {
        var time = new LabTime();
        Clock clock = time.withZone(ZoneOffset.UTC);
        return switch (experiment) {
            case LOCKOUT -> lockout(time, clock);
            case TOKEN_BUCKET -> tokenBucket(time, clock);
            case DISTRIBUTED -> distributed(clock);
            case USER_ENUMERATION -> userEnumeration(clock);
        };
    }

    private static Run lockout(LabTime time, Clock clock) {
        var guard = new LoginAttemptGuard(5, Duration.ofMinutes(15), clock);
        var provider = provider(new BCryptPasswordEncoder(), guard);
        var scenarios = new ArrayList<Scenario>();
        for (int attempt = 1; attempt <= 5; attempt++) {
            String label = TraceText.get("sec05.lockout.wrong", attempt);
            scenarios.add(login(label, BAD_CREDENTIALS, guardedLogin(provider, guard, WRONG_PASSWORD)));
        }
        scenarios.add(login(
                TraceText.get("sec05.lockout.locked"),
                "LockedException",
                guardedLogin(provider, guard, DEMO_PASSWORD)));
        time.advance(Duration.ofMinutes(15).plusSeconds(1));
        scenarios.add(login(
                TraceText.get("sec05.lockout.unlocked"), AUTHENTICATED, guardedLogin(provider, guard, DEMO_PASSWORD)));
        return new Run(
                scenarios,
                List.of(calculation(TraceText.get("sec05.lockout.failures"), 0, guard.failureCount(USERNAME))));
    }

    private static String guardedLogin(DaoAuthenticationProvider provider, LoginAttemptGuard guard, String password) {
        String result = authenticate(provider, USERNAME, password);
        if (AUTHENTICATED.equals(result)) {
            guard.recordSuccess(USERNAME);
        } else if (BadCredentialsException.class.getSimpleName().equals(result)) {
            guard.recordFailure(USERNAME);
        }
        return result;
    }

    private static Run tokenBucket(LabTime time, Clock clock) {
        var bucket = new TokenBucket(5, clock);
        var scenarios = new ArrayList<Scenario>();
        int allowedAtStart = bucketRequests(bucket, scenarios, 1, 7, 5, 0);
        time.advance(Duration.ofSeconds(2));
        int allowedAfterRefill = bucketRequests(bucket, scenarios, 8, 3, 2, 2);
        return new Run(
                scenarios,
                List.of(
                        calculation(TraceText.get("sec05.token.allowed", 0), 5, allowedAtStart),
                        calculation(TraceText.get("sec05.token.rejected", 0), 2, 7 - allowedAtStart),
                        calculation(TraceText.get("sec05.token.allowed", 2), 2, allowedAfterRefill),
                        calculation(TraceText.get("sec05.token.rejected", 2), 1, 3 - allowedAfterRefill)));
    }

    private static int bucketRequests(
            TokenBucket bucket, List<Scenario> scenarios, int first, int total, int expectedAllowed, int second) {
        int allowed = 0;
        for (int offset = 0; offset < total; offset++) {
            var decision = bucket.request();
            String label = TraceText.get("sec05.token.request", first + offset, second);
            boolean expected = offset < expectedAllowed;
            String expectedValue = expected ? "200" : "429, Retry-After: 1";
            String observed = decision.allowed()
                    ? Integer.toString(HttpStatus.OK.value())
                    : HttpStatus.TOO_MANY_REQUESTS.value() + ", Retry-After: " + decision.retryAfterSeconds();
            scenarios.add(new Scenario(label, expected, decision.allowed(), expectedValue, observed));
            if (decision.allowed()) {
                allowed++;
            }
        }
        return allowed;
    }

    private static Run distributed(Clock clock) {
        var userGuard = new LoginAttemptGuard(5, Duration.ofMinutes(15), clock);
        var ipGuard = new PerIpFixedWindow(5, Duration.ofMinutes(1), clock);
        var scenarios = new ArrayList<Scenario>();
        int blockedByUser = 0;
        int blockedByIp = 0;
        int firstIpBlock = 0;
        for (int attempt = 1; attempt <= 10; attempt++) {
            String username = "user-" + attempt;
            // Feed each simulated wrong password to both policies independently.
            boolean userBlocked = userGuard.isLocked(username);
            if (userBlocked) {
                blockedByUser++;
            } else {
                userGuard.recordFailure(username);
            }
            boolean ipBlocked = !ipGuard.allow("192.0.2.1");
            if (ipBlocked) {
                blockedByIp++;
                if (blockedByIp == 1) {
                    firstIpBlock = attempt;
                }
            }

            boolean expectedIpBlock = attempt > 5;
            scenarios.add(new Scenario(
                    TraceText.get("sec05.distributed.attempt", attempt),
                    !expectedIpBlock,
                    !userBlocked && !ipBlocked,
                    blockDecision(false, expectedIpBlock),
                    blockDecision(userBlocked, ipBlocked)));
        }
        return new Run(
                scenarios,
                List.of(
                        calculation(TraceText.get("sec05.distributed.user-blocks"), 0, blockedByUser),
                        calculation(TraceText.get("sec05.distributed.ip-blocks"), 5, blockedByIp),
                        calculation(TraceText.get("sec05.distributed.first-ip-block"), 6, firstIpBlock)));
    }

    private static String blockDecision(boolean userBlocked, boolean ipBlocked) {
        return TraceText.get("sec05.distributed.decision", userBlocked, ipBlocked);
    }

    private static Run userEnumeration(Clock clock) {
        var encoder = new CountingPasswordEncoder(new BCryptPasswordEncoder());
        var provider = provider(encoder, new LoginAttemptGuard(5, Duration.ofMinutes(15), clock));

        String known = authenticate(provider, USERNAME, WRONG_PASSWORD);
        int knownMatches = encoder.matchesCalls();
        String unknown = authenticate(provider, "unknown", WRONG_PASSWORD);
        int unknownMatches = encoder.matchesCalls() - knownMatches;

        return new Run(
                List.of(
                        login(TraceText.get("sec05.enumeration.known"), BAD_CREDENTIALS, known),
                        login(TraceText.get("sec05.enumeration.unknown"), BAD_CREDENTIALS, unknown)),
                List.of(
                        calculation(
                                TraceText.get("sec05.enumeration.hide"), true, provider.isHideUserNotFoundExceptions()),
                        calculation(TraceText.get("sec05.enumeration.known-matches"), 1, knownMatches),
                        calculation(TraceText.get("sec05.enumeration.unknown-matches"), 1, unknownMatches)));
    }

    private static DaoAuthenticationProvider provider(PasswordEncoder encoder, LoginAttemptGuard guard) {
        var users = new LabUserDetailsService(encoder.encode(DEMO_PASSWORD), guard);
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return provider;
    }

    private static String authenticate(DaoAuthenticationProvider provider, String username, String password) {
        try {
            var result = provider.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
            return result.isAuthenticated() ? AUTHENTICATED : "UNAUTHENTICATED";
        } catch (AuthenticationException failure) {
            return failure.getClass().getSimpleName();
        }
    }

    private static Scenario login(String label, String expected, String observed) {
        return new Scenario(label, AUTHENTICATED.equals(expected), AUTHENTICATED.equals(observed), expected, observed);
    }

    private static Calculation calculation(String label, Object expected, Object observed) {
        return new Calculation(
                label,
                expected.getClass().getSimpleName(),
                observed.toString(),
                expected.toString(),
                expected.equals(observed));
    }

    record Run(List<Scenario> scenarios, List<Calculation> summary) {
        List<Row> matrixRows() {
            return scenarios.stream().map(Scenario::matrixRow).toList();
        }

        List<Calculation> calculations() {
            return Stream.concat(scenarios.stream().map(Scenario::calculation), summary.stream())
                    .toList();
        }
    }

    record Scenario(
            String label, boolean expectedDecision, boolean observedDecision, String expected, String observed) {
        Row matrixRow() {
            return new Row(label, List.of(expectedDecision, observedDecision, expected.equals(observed)));
        }

        Calculation calculation() {
            return RateLimitExperimentRunner.calculation(label, expected, observed);
        }
    }
}
