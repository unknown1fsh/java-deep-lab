package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.stepper.service.StepperService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The lab control channel (TE-05) over a real WebSocket: the handshake through Spring Security and the origin check,
 * run ownership between two connections, and release of a closed connection's runs. Expiry of abandoned runs needs a
 * short idle timeout and runs in {@link LabControlExpiryIntegrationTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"education", "test"})
class LabControlWebSocketIntegrationTest {

    private static final String ALLOWED_ORIGIN = "http://localhost:5173";
    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private StepperService stepper;

    @Test
    void onlyTheConnectionThatStartedARunCanControlIt() throws Exception {
        Client owner = connect(ALLOWED_ORIGIN);
        Client intruder = connect(ALLOWED_ORIGIN);
        try {
            assertThat(owner.next().get("type").asString()).isEqualTo("ready");
            assertThat(intruder.next().get("scenarios").get(0).asString()).isEqualTo("lost-update");

            owner.send("{\"type\":\"start\",\"scenario\":\"lost-update\"}");
            JsonNode started = owner.next();
            assertThat(started.get("type").asString()).isEqualTo("state");
            String runId = started.get("run").get("runId").asString();

            intruder.send("{\"type\":\"step\",\"runId\":\"" + runId + "\",\"thread\":\"A\"}");
            JsonNode refused = intruder.next();
            assertThat(refused.get("type").asString()).isEqualTo("error");
            assertThat(refused.get("code").asString()).isEqualTo("RUN_NOT_FOUND");
            intruder.send("{\"type\":\"cancel\",\"runId\":\"" + runId + "\"}");
            assertThat(intruder.next().get("code").asString()).isEqualTo("RUN_NOT_FOUND");

            owner.send("{\"type\":\"step\",\"runId\":\"" + runId + "\",\"thread\":\"A\"}");
            JsonNode stepped = owner.next();
            assertThat(stepped.get("run").get("history")).hasSize(1);
            assertThat(stepped.get("run").get("history").get(0).asString()).isEqualTo("A:read");
        } finally {
            owner.close();
            intruder.close();
        }
    }

    @Test
    void closingTheConnectionReleasesItsRunsAtOnce() throws Exception {
        Client client = connect(ALLOWED_ORIGIN);
        client.next();
        client.send("{\"type\":\"start\",\"scenario\":\"lost-update\"}");
        assertThat(client.next().get("type").asString()).isEqualTo("state");

        client.close();

        // The idle timeout is the default two minutes here, so only the close can release the run this fast.
        await().atMost(WAIT).until(() -> stepper.activeRuns() == 0);
    }

    @Test
    void malformedCommandsGetAnErrorAndKeepTheConnection() throws Exception {
        Client client = connect(ALLOWED_ORIGIN);
        try {
            client.next();
            client.send("not json");
            assertThat(client.next().get("code").asString()).isEqualTo("INVALID_COMMAND");
            client.send("{\"type\":\"start\"}");
            assertThat(client.next().get("code").asString()).isEqualTo("UNKNOWN_SCENARIO");
            client.send("{\"type\":\"step\",\"runId\":null,\"thread\":null}");
            assertThat(client.next().get("code").asString()).isEqualTo("RUN_NOT_FOUND");
            client.send("{\"type\":\"dance\"}");
            assertThat(client.next().get("code").asString()).isEqualTo("INVALID_COMMAND");
            client.send("{\"type\":\"start\",\"scenario\":\"lost-update\",\"padding\":\"" + "x".repeat(5000) + "\"}");
            assertThat(client.next().get("code").asString()).isEqualTo("MESSAGE_TOO_LARGE");
            assertThat(client.session.isOpen()).isTrue();
        } finally {
            client.close();
        }
    }

    @Test
    void handshakeFromAnotherSiteIsRejected() {
        assertThatThrownBy(() -> connect("https://evil.example")).isInstanceOf(ExecutionException.class);
    }

    private Client connect(String origin) throws Exception {
        return connect(port, origin);
    }

    /** Opens the channel with the given Origin header; shared with {@link LabControlExpiryIntegrationTest}. */
    static Client connect(int port, String origin) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(origin);
        BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        TextWebSocketHandler handler = new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                inbox.add(message.getPayload());
            }
        };
        WebSocketSession session = new StandardWebSocketClient()
                .execute(handler, headers, URI.create("ws://localhost:" + port + "/api/v1/lab-control"))
                .get(WAIT.toSeconds(), TimeUnit.SECONDS);
        return new Client(session, inbox);
    }

    record Client(WebSocketSession session, BlockingQueue<String> inbox) {

        void send(String payload) throws Exception {
            session.sendMessage(new TextMessage(payload));
        }

        JsonNode next() throws InterruptedException {
            String payload = inbox.poll(WAIT.toSeconds(), TimeUnit.SECONDS);
            assertThat(payload).as("a message within %s", WAIT).isNotNull();
            return JSON.readTree(payload);
        }

        void close() throws Exception {
            if (session.isOpen()) {
                session.close();
            }
        }
    }
}
