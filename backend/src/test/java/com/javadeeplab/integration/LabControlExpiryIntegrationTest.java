package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.javadeeplab.integration.LabControlWebSocketIntegrationTest.Client;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.stepper.service.StepperService;

import tools.jackson.databind.JsonNode;

/** An abandoned run of the lab control channel (TE-05) is cleaned up after the idle timeout, here shortened to 1s. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lab.stepper.idle-timeout=1s", "lab.stepper.cleanup-interval=200ms"})
@ActiveProfiles({"education", "test"})
class LabControlExpiryIntegrationTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private StepperService stepper;

    @Test
    void abandonedRunIsCleanedUpAndTheClientIsTold() throws Exception {
        Client idle = connect("http://localhost:5173");
        idle.next();
        idle.send("{\"type\":\"start\",\"scenario\":\"lost-update\"}");
        String runId = idle.next().get("run").get("runId").asString();

        JsonNode expired = idle.next();
        assertThat(expired.get("type").asString()).isEqualTo("expired");
        assertThat(expired.get("runId").asString()).isEqualTo(runId);
        idle.send("{\"type\":\"step\",\"runId\":\"" + runId + "\",\"thread\":\"A\"}");
        assertThat(idle.next().get("code").asString()).isEqualTo("RUN_NOT_FOUND");

        assertThat(stepper.activeRuns()).isZero();
        idle.close();
    }

    private Client connect(String origin) throws Exception {
        return LabControlWebSocketIntegrationTest.connect(port, origin);
    }
}
