package com.javadeeplab.publicdemo.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;
import com.javadeeplab.publicdemo.service.AttackShield;
import com.javadeeplab.shared.exception.ErrorCode;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;

class AttackShieldFilterTest {

    private static final PublicDemoProperties.Shield LIMITS =
            new PublicDemoProperties.Shield(true, Duration.ofMinutes(1), 1000, 1000, 1000, 2, Duration.ofMinutes(10));

    private final ProblemResponseWriter problems = mock(ProblemResponseWriter.class);
    private final AttackShieldFilter filter =
            new AttackShieldFilter(true, new AttackShield(LIMITS, Clock.systemUTC()), problems);

    @Test
    void anOpenSitePassesRequestsThrough() throws Exception {
        MockHttpServletResponse response = run("GET", "/api/v1/laboratories", 200);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void afterAnAttackApiCallsGetA503Problem() throws Exception {
        tripWithFailedLogins();

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/laboratories");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());

        verify(problems).write(any(), any(), eq(ErrorCode.PROTECTION_MODE), anyString());
        assertThat(Long.parseLong(response.getHeader(HttpHeaders.RETRY_AFTER))).isBetween(600L, 660L);
    }

    @Test
    void afterAnAttackBrowsersGetTheMaintenancePage() throws Exception {
        tripWithFailedLogins();

        MockHttpServletResponse response = run("GET", "/labs/product-crud", 200);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentType()).startsWith("text/html");
        assertThat(response.getHeader("Content-Security-Policy")).contains("default-src 'none'");
        assertThat(response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("protection mode")
                .contains("koruma moduna");
    }

    @Test
    void theHealthCheckStaysReachable() throws Exception {
        tripWithFailedLogins();

        assertThat(run("GET", "/actuator/health", 200).getStatus()).isEqualTo(200);
    }

    @Test
    void failedLoginsAreCountedOnlyOnTheLoginEndpoint() throws Exception {
        for (int i = 0; i < 5; i++) {
            run("POST", "/api/v1/products", 401);
        }

        assertThat(run("GET", "/api/v1/laboratories", 200).getStatus()).isEqualTo(200);
    }

    private void tripWithFailedLogins() throws Exception {
        for (int i = 0; i < 3; i++) {
            run("POST", RateLimitFilter.LOGIN_PATH, 401);
        }
    }

    /** Runs one request through the filter with a chain that answers {@code status}. */
    private MockHttpServletResponse run(String method, String path, int status) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("203.0.113.7");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, ServletResponse res) {
                ((HttpServletResponse) res).setStatus(status);
            }
        });
        return response;
    }
}
