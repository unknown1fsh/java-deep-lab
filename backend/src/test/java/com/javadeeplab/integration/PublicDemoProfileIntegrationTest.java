package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.publicdemo.service.DemoDataResetJob;
import com.jayway.jsonpath.JsonPath;

/**
 * The hardened {@code public-demo} profile (#38): trace isolation between visitors, rate limits, the request size
 * limit, the scheduled data reset, closed admin surfaces and security headers.
 *
 * <p>Every test sends from its own client IP so the per-IP budgets of different tests never interact.
 */
@SpringBootTest(
        properties = {
            "lab.public-demo.rate-limit.per-ip=30",
            "lab.public-demo.rate-limit.per-session=30",
            "lab.public-demo.rate-limit.login-per-ip=3",
            "lab.public-demo.data-reset-interval=1h"
        })
@AutoConfigureMockMvc
@ActiveProfiles({"public-demo", "test"})
class PublicDemoProfileIntegrationTest {

    private static final AtomicInteger NEXT_IP = new AtomicInteger(1);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DemoDataResetJob resetJob;

    @Autowired
    private ScheduledAnnotationBeanPostProcessor scheduler;

    @Test
    void oneSessionCannotReadAnotherSessionsTrace() throws Exception {
        String ip = nextIp();
        String alice = newSession();
        String bob = newSession();
        String token = bearer("customer", ip);
        String traceId = mvc.perform(from(ip, get("/api/v1/products/1"))
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .header("X-Lab-Session", alice))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("X-Trace-Id");
        assertThat(traceId).isNotBlank();

        // The owner reads it, by header or (for the export download link) by query parameter.
        mvc.perform(from(ip, get("/api/v1/traces/" + traceId)).header("X-Lab-Session", alice))
                .andExpect(status().isOk());
        mvc.perform(from(ip, get("/api/v1/traces/" + traceId + "/export")).param("session", alice))
                .andExpect(status().isOk())
                // An export is made to be shared, so it must not carry the session id that unlocks the other traces.
                .andExpect(jsonPath("$.summary.labSessionId").doesNotExist())
                .andExpect(jsonPath("$.events[0].labSessionId").doesNotExist())
                .andExpect(result ->
                        assertThat(result.getResponse().getContentAsString()).doesNotContain(alice));
        // Another session gets the same answer as for a trace that does not exist.
        mvc.perform(from(ip, get("/api/v1/traces/" + traceId)).header("X-Lab-Session", bob))
                .andExpect(status().isNotFound());
        mvc.perform(from(ip, get("/api/v1/traces/" + traceId + "/export")).param("session", bob))
                .andExpect(status().isNotFound());
        mvc.perform(from(ip, get("/api/v1/traces/" + traceId))).andExpect(status().isNotFound());
        mvc.perform(from(ip, get("/api/v1/traces").param("session", bob)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(from(ip, get("/api/v1/traces").param("session", alice)))
                .andExpect(jsonPath("$[0].traceId").value(traceId));
        // Shared and guessable channels are closed: no listing everything, no "all" stream, no short ids.
        mvc.perform(from(ip, get("/api/v1/traces"))).andExpect(status().isBadRequest());
        mvc.perform(from(ip, get("/api/v1/traces/stream").param("session", "all")))
                .andExpect(status().isBadRequest());
        mvc.perform(from(ip, get("/api/v1/traces/stream").param("session", "anonymous")))
                .andExpect(status().isBadRequest());
        mvc.perform(from(ip, get("/api/v1/traces/stream").param("session", "tab-1234")))
                .andExpect(status().isBadRequest());
        mvc.perform(from(ip, delete("/api/v1/traces").param("session", "all"))).andExpect(status().isBadRequest());
    }

    @Test
    void exceedingTheIpBudgetAnswers429WithRetryAfter() throws Exception {
        String ip = nextIp();
        for (int i = 0; i < 30; i++) {
            mvc.perform(from(ip, get("/api/v1/laboratories"))).andExpect(status().isOk());
        }
        mvc.perform(from(ip, get("/api/v1/laboratories")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
        // Another client is unaffected.
        mvc.perform(from(nextIp(), get("/api/v1/laboratories"))).andExpect(status().isOk());
    }

    @Test
    void aSessionIsLimitedEvenWhenItSwitchesIps() throws Exception {
        String session = newSession();
        for (int i = 0; i < 30; i++) {
            mvc.perform(from(nextIp(), get("/api/v1/laboratories")).header("X-Lab-Session", session))
                    .andExpect(status().isOk());
        }
        mvc.perform(from(nextIp(), get("/api/v1/laboratories")).header("X-Lab-Session", session))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void passwordGuessingIsLimitedPerIp() throws Exception {
        String ip = nextIp();
        for (int i = 0; i < 3; i++) {
            // An encoded spelling of the same endpoint counts against the same budget.
            String path = i % 2 == 0 ? "/api/v1/auth/login" : "/api/v1/auth/%6Cogin";
            mvc.perform(from(ip, post(URI.create(path)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"guess-" + i + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(from(ip, post("/api/v1/auth/login"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"guess-4\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
    }

    @Test
    void oversizedBodiesAreRejectedWith413() throws Exception {
        String ip = nextIp();
        String huge = "{\"sku\":\"" + "A".repeat(20_000) + "\"}";
        mvc.perform(from(ip, post("/api/v1/products"))
                        .header(HttpHeaders.AUTHORIZATION, bearer("admin", ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(huge))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_TOO_LARGE"));
    }

    @Test
    void scheduledResetRestoresSeedDataAndVisitorsCannotResetOnDemand() throws Exception {
        String ip = nextIp();
        String admin = bearer("admin", ip);
        String location = mvc.perform(from(ip, post("/api/v1/products"))
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"DEMO-RESET-%s","name":"Visitor product","price":10.00,"currency":"TRY",\
                                "stockQuantity":1,"categoryId":1}""".formatted(
                                UUID.randomUUID().toString().substring(0, 8).toUpperCase())))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.LOCATION);
        String path = location.substring(location.indexOf("/api/"));
        mvc.perform(from(ip, get(path)).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());

        // Even the demo admin cannot trigger a reset over HTTP in this profile.
        mvc.perform(from(ip, post("/api/v1/laboratories/product-crud/reset")).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isForbidden());

        // The job is scheduled at the configured interval...
        assertThat(scheduler.getScheduledTasks()).anySatisfy(task -> {
            assertThat(task.getTask().getRunnable().toString()).contains("DemoDataResetJob.resetAll");
            assertThat(task.getTask()).isInstanceOf(FixedDelayTask.class);
            assertThat(((FixedDelayTask) task.getTask()).getIntervalDuration()).isEqualTo(Duration.ofHours(1));
        });
        // ...and one run returns the data to its seed: the visitor's product is gone.
        resetJob.resetAll();
        mvc.perform(from(ip, get(path)).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
        mvc.perform(from(ip, get("/api/v1/products/1")).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk());
    }

    @Test
    void adminSurfacesAreClosedAndSecurityHeadersAreSent() throws Exception {
        String ip = nextIp();
        mvc.perform(from(ip, get("/actuator/health"))).andExpect(status().isOk());
        mvc.perform(from(ip, get("/actuator/metrics")).header(HttpHeaders.AUTHORIZATION, bearer("admin", ip)))
                .andExpect(
                        result -> assertThat(result.getResponse().getStatus()).isIn(401, 403, 404));
        mvc.perform(from(ip, get("/v3/api-docs")))
                .andExpect(
                        result -> assertThat(result.getResponse().getStatus()).isIn(401, 403, 404));
        mvc.perform(from(ip, get("/api/v1/runtime")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicDemo").value(true))
                .andExpect(jsonPath("$.dataResetMinutes").value(60))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(result -> assertThat(result.getResponse().getHeader("Content-Security-Policy"))
                        .contains("default-src 'self'")
                        .contains("frame-ancestors 'none'"));
        // HSTS is sent only over HTTPS (behind the proxy, X-Forwarded-Proto makes the request secure).
        mvc.perform(from(ip, get("/api/v1/runtime")).secure(true))
                .andExpect(header().exists("Strict-Transport-Security"));
    }

    private String bearer(String username, String ip) throws Exception {
        MvcResult result = mvc.perform(from(ip, post("/api/v1/auth/demo-login"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static MockHttpServletRequestBuilder from(String ip, MockHttpServletRequestBuilder request) {
        return request.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
    }

    private static String nextIp() {
        return "203.0.113." + NEXT_IP.getAndIncrement();
    }

    private static String newSession() {
        return "it-" + UUID.randomUUID();
    }
}
