package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Audit;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Calculation;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Matrix;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Row;
import com.javadeeplab.security.useradmin.service.impl.UserAdminLabServiceImpl;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
@Timeout(30)
class UserAdminLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/user-admin/";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Row ALICE_ADMIN = new Row("alice", List.of(true, false, false));
    private static final Row BOB_MANAGER = new Row("bob", List.of(false, true, false));
    private static final Row CAROL_VIEWER = new Row("carol", List.of(false, false, true));
    private static final Row DAVE_EMPTY = new Row("dave", List.of(false, false, false));
    private static final List<Row> SEED = List.of(ALICE_ADMIN, BOB_MANAGER, CAROL_VIEWER, DAVE_EMPTY);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void assignRole() throws Exception {
        assertRun(
                "assign-role",
                SEED,
                List.of(ALICE_ADMIN, BOB_MANAGER, CAROL_VIEWER, new Row("dave", List.of(false, true, false))),
                List.of(new Audit("alice", "GRANT", "dave", "MANAGER", "ALLOWED", "ALLOWED")),
                1,
                0);
    }

    @Test
    void privilegeEscalation() throws Exception {
        assertRun(
                "privilege-escalation",
                SEED,
                List.of(ALICE_ADMIN, BOB_MANAGER, CAROL_VIEWER, new Row("dave", List.of(false, false, true))),
                List.of(
                        new Audit("bob", "GRANT", "bob", "ADMIN", "DENIED", "PRIVILEGE_ESCALATION"),
                        new Audit("bob", "GRANT", "carol", "ADMIN", "DENIED", "PRIVILEGE_ESCALATION"),
                        new Audit("bob", "GRANT", "dave", "VIEWER", "ALLOWED", "ALLOWED")),
                1,
                2);
    }

    @Test
    void lastAdminGuard() throws Exception {
        var trace = assertRun(
                "last-admin-guard",
                List.of(
                        ALICE_ADMIN,
                        BOB_MANAGER,
                        CAROL_VIEWER,
                        DAVE_EMPTY,
                        new Row("erin", List.of(true, false, false))),
                List.of(
                        ALICE_ADMIN,
                        BOB_MANAGER,
                        CAROL_VIEWER,
                        DAVE_EMPTY,
                        new Row("erin", List.of(false, false, false))),
                List.of(
                        new Audit("alice", "REVOKE", "erin", "ADMIN", "ALLOWED", "ALLOWED"),
                        new Audit("erin", "REVOKE", "alice", "ADMIN", "DENIED", "LAST_ADMIN")),
                1,
                1);
        assertThat(trace.stream()
                        .filter(event -> event.eventType() == EventType.SQL)
                        .map(TraceEvent::sqlStatement)
                        .filter(sql -> sql != null && sql.contains("FOR UPDATE OF ur")))
                .hasSize(2);
        assertThat(trace).anySatisfy(event -> assertThat(event.data()).containsEntry("contenderBlocked", true));
    }

    @Test
    void selfLockout() throws Exception {
        assertRun(
                "self-lockout",
                SEED,
                SEED,
                List.of(new Audit("alice", "REVOKE", "alice", "ADMIN", "DENIED", "SELF_LOCKOUT")),
                0,
                1);
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }

    @Test
    void servesTheTurkishLabAndCatalogOverlay() throws Exception {
        mvc.perform(get("/api/v1/laboratories/user-admin").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Kullan\u0131c\u0131 Y\u00f6netimi Lab\u0131"))
                .andExpect(jsonPath("$.scenarios.length()").value(4));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[4].modules[3].id").value("sec-user-admin"))
                .andExpect(jsonPath("$.groups[4].modules[3].title").value("Kullan\u0131c\u0131 Y\u00f6netimi"))
                .andExpect(jsonPath("$.groups[4].modules[3].phase").value(5))
                .andExpect(jsonPath("$.groups[4].modules[3].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[4].modules[3].laboratoryIds[0]").value("user-admin"));
    }

    private List<TraceEvent> assertRun(
            String slug, List<Row> before, List<Row> after, List<Audit> audits, int allowed, int denied)
            throws Exception {
        var session = "user-admin-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + slug)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "user-admin")
                        .header("X-Lab-Scenario", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        var result = MAPPER.readValue(response.getContentAsString(StandardCharsets.UTF_8), UserAdminLabResult.class);
        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.before()).isEqualTo(matrix("User roles before the experiment", before));
        assertThat(result.after()).isEqualTo(matrix("User roles after the experiment", after));
        assertThat(result.decisions()).containsExactlyElementsOf(audits);
        assertThat(result.calculations())
                .allMatch(Calculation::exact)
                .contains(
                        number("audit rows", audits.size()), number("ALLOWED audit rows", allowed),
                        number("DENIED audit rows", denied), number("rows left by this request", 0));

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var trace = traceStore.events(traceId).orElseThrow();
        var observed = trace.stream()
                .filter(event -> event.data() != null
                        && (event.data().containsKey("calculations")
                                || event.data().containsKey("matrix")))
                .toList();
        assertThat(observed).hasSize(3).allSatisfy(note -> {
            assertThat(note.className()).isEqualTo(UserAdminLabServiceImpl.class.getName());
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        assertThat(MAPPER.<JsonNode>valueToTree(observed.get(0).data().get("matrix")))
                .isEqualTo(MAPPER.valueToTree(result.before()));
        assertThat(MAPPER.<JsonNode>valueToTree(observed.get(1).data().get("matrix")))
                .isEqualTo(MAPPER.valueToTree(result.after()));
        assertThat(MAPPER.<JsonNode>valueToTree(observed.get(2).data().get("calculations")))
                .isEqualTo(MAPPER.valueToTree(result.calculations()));
        assertThat(trace.stream()
                        .filter(event -> event.data() != null
                                && event.data().containsKey("decision")
                                && UserAdminLabServiceImpl.class.getName().equals(event.className()))
                        .map(event -> MAPPER.convertValue(event.data(), Audit.class)))
                .containsExactlyElementsOf(audits);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_sec_user", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_sec_user_role", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM lab_sec_audit", Long.class))
                .isZero();
        return trace;
    }

    private static Matrix matrix(String title, List<Row> rows) {
        return new Matrix(title, "User", List.of("ADMIN", "MANAGER", "VIEWER"), rows);
    }

    private static Calculation number(String expression, int number) {
        String value = Integer.toString(number);
        return new Calculation(expression, "Integer", value, value, true);
    }
}
