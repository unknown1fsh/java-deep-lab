package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Calculation;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Matrix;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Row;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixLabServiceImpl;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
@Timeout(30)
class PermissionMatrixLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/permission-matrix/";
    private static final String LAB = "/api/v1/laboratories/permission-matrix";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final List<String> PERMISSIONS = List.of(
            "AUDIT_VIEW",
            "ORDER_APPROVE",
            "ORDER_CANCEL",
            "ORDER_READ",
            "PAYMENT_REFUND",
            "PRODUCT_CREATE",
            "PRODUCT_DELETE",
            "PRODUCT_READ",
            "PRODUCT_UPDATE",
            "REPORT_VIEW",
            "USER_CREATE",
            "USER_DELETE",
            "USER_READ",
            "USER_UPDATE");
    private static final List<String> ENDPOINTS = List.of(
            "DELETE /api/v1/products/{id}",
            "GET /api/v1/categories",
            "GET /api/v1/products",
            "GET /api/v1/products/{id}",
            "PATCH /api/v1/products/{id}",
            "PATCH /api/v1/products/{id}/dynamic",
            "POST /api/v1/laboratories/{id}/reset",
            "POST /api/v1/products",
            "PUT /api/v1/products/{id}");
    private static final List<String> AUTHORITY_EXPRESSIONS = List.of(
            "hasRole('ADMIN')",
            "hasAuthority('ROLE_ADMIN')",
            "hasAuthority('ADMIN')",
            "hasAuthority('PRODUCT_DELETE')");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void rolePermissionsMatrixMatchesTheSeededRolePermissionLinks() throws Exception {
        var expected = new Matrix(
                "role × permission from role_permission",
                "Role",
                PERMISSIONS,
                List.of(
                        new Row(
                                "ADMIN",
                                List.of(
                                        false, true, true, true, true, true, true, true, true, true, true, true, true,
                                        true)),
                        new Row(
                                "AUDITOR",
                                List.of(
                                        true, false, false, true, false, false, false, true, false, true, false, false,
                                        true, false)),
                        new Row(
                                "CUSTOMER",
                                List.of(
                                        false, false, true, true, false, false, false, true, false, false, false, false,
                                        false, false)),
                        new Row(
                                "EMPLOYEE",
                                List.of(
                                        false, false, false, true, false, false, false, true, false, false, false,
                                        false, false, false)),
                        new Row(
                                "GUEST",
                                List.of(
                                        false, false, false, false, false, false, false, true, false, false, false,
                                        false, false, false)),
                        new Row(
                                "MANAGER",
                                List.of(
                                        false, true, false, true, false, true, false, true, true, true, false, false,
                                        false, false)),
                        new Row(
                                "SUPER_ADMIN",
                                List.of(
                                        true, true, true, true, true, true, true, true, true, true, true, true, true,
                                        true)),
                        new Row(
                                "SUPPORT",
                                List.of(
                                        false, false, false, true, false, false, false, true, false, false, false,
                                        false, true, false))));
        var calculations = List.of(
                integer("roles in the role table", 8),
                integer("permissions in the permission table", 14),
                integer("role_permission links", 47),
                integer("ADMIN permission count", 13),
                integer("AUDITOR permission count", 5),
                integer("CUSTOMER permission count", 3),
                integer("EMPLOYEE permission count", 2),
                integer("GUEST permission count", 1),
                integer("MANAGER permission count", 6),
                integer("SUPER_ADMIN permission count", 14),
                integer("SUPPORT permission count", 3),
                bool("ADMIN × PRODUCT_DELETE", true),
                bool("MANAGER × PRODUCT_DELETE", false),
                bool("ADMIN × AUDIT_VIEW", false),
                bool("GUEST × PRODUCT_DELETE", false),
                bool("GUEST × PRODUCT_READ", true));

        runExperiment("role-permissions", expected, calculations);
    }

    @Test
    void endpointAccessEvaluatesEveryPreAuthorizeEndpointForEachRole() throws Exception {
        var expected = new Matrix(
                "role × @PreAuthorize endpoint",
                "Role",
                ENDPOINTS,
                List.of(
                        new Row("ADMIN", allTrue(9)),
                        new Row("AUDITOR", productReadOnly()),
                        new Row("CUSTOMER", productReadOnly()),
                        new Row("EMPLOYEE", productReadOnly()),
                        new Row("GUEST", productReadOnly()),
                        new Row("MANAGER", List.of(false, true, true, true, true, true, true, true, true)),
                        new Row("SUPER_ADMIN", allTrue(9)),
                        new Row("SUPPORT", productReadOnly())));
        var calculations = List.of(
                integer("@PreAuthorize endpoints", 9),
                bool("ADMIN × DELETE /api/v1/products/{id}", true),
                bool("MANAGER × DELETE /api/v1/products/{id}", false),
                bool("GUEST × DELETE /api/v1/products/{id}", false),
                bool("GUEST × GET /api/v1/products/{id}", true),
                bool("ADMIN × POST /api/v1/laboratories/{id}/reset", true),
                bool("MANAGER × POST /api/v1/laboratories/{id}/reset", true),
                bool("GUEST × POST /api/v1/laboratories/{id}/reset", false),
                bool("SUPER_ADMIN × DELETE /api/v1/products/{id}", true));

        runExperiment("endpoint-access", expected, calculations);
    }

    @Test
    void roleVsAuthorityComparesHasRoleWithHasAuthority() throws Exception {
        var expected = new Matrix(
                "role × SpEL authority expression",
                "Role",
                AUTHORITY_EXPRESSIONS,
                List.of(
                        new Row("ADMIN", List.of(true, true, false, true)),
                        new Row("GUEST", List.of(false, false, false, false))));
        var calculations = List.of(
                integer("roles evaluated", 2),
                bool("ADMIN × hasRole('ADMIN')", true),
                bool("ADMIN × hasAuthority('ROLE_ADMIN')", true),
                bool("ADMIN × hasAuthority('ADMIN')", false),
                bool("ADMIN × hasAuthority('PRODUCT_DELETE')", true),
                bool("GUEST × hasRole('ADMIN')", false),
                bool("GUEST × hasAuthority('ROLE_ADMIN')", false),
                bool("GUEST × hasAuthority('ADMIN')", false),
                bool("GUEST × hasAuthority('PRODUCT_DELETE')", false),
                bool("hasRole('ADMIN') equals hasAuthority('ROLE_ADMIN') for every role", true),
                bool("hasAuthority('ADMIN') false for every role", true));

        runExperiment("role-vs-authority", expected, calculations);
    }

    @Test
    void resolvesCatalogAndLabTranslations() throws Exception {
        mvc.perform(get(LAB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios.length()").value(3))
                .andExpect(
                        jsonPath("$.scenarios[1].title")
                                .value(
                                        "endpoint-access: the real @PreAuthorize rules decide which role reaches which endpoint"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("matrix-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get(LAB).param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("İzin Matrisi Labı"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[4].id").value("security"))
                .andExpect(jsonPath("$.groups[4].modules[2].id").value("sec-permission-matrix"))
                .andExpect(jsonPath("$.groups[4].modules[2].title").value("İzin Matrisi"))
                .andExpect(jsonPath("$.groups[4].modules[2].phase").value(5))
                .andExpect(jsonPath("$.groups[4].modules[2].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[4].modules[2].laboratoryIds[0]").value("permission-matrix"));
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }

    private void runExperiment(String slug, Matrix expectedMatrix, List<Calculation> expectedFacts) throws Exception {
        var session = "permission-matrix-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + slug)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "permission-matrix")
                        .header("X-Lab-Scenario", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        var result =
                MAPPER.readValue(response.getContentAsString(StandardCharsets.UTF_8), PermissionMatrixLabResult.class);
        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.matrix()).isEqualTo(expectedMatrix);

        var expectedCalculations = new ArrayList<>(expectedFacts);
        expectedCalculations.add(rowsChanged(0));
        assertThat(result.calculations()).containsExactlyElementsOf(expectedCalculations);

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var trace = traceStore.events(traceId).orElseThrow();
        var labEvents = trace.stream()
                .filter(event -> event.data() != null
                        && (event.data().containsKey("matrix") || event.data().containsKey("calculations")))
                .toList();
        assertThat(labEvents).hasSize(2);

        var matrixNote = labEvents.stream()
                .filter(event -> event.data().containsKey("matrix"))
                .findFirst()
                .orElseThrow();
        assertThat(matrixNote.className()).isEqualTo(PermissionMatrixLabServiceImpl.class.getName());
        assertThat(matrixNote.eventType()).isEqualTo(EventType.NOTE);
        assertThat(matrixNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(matrixNote.status()).isEqualTo(TraceStatus.SUCCESS);
        JsonNode actualMatrix = MAPPER.valueToTree(matrixNote.data().get("matrix"));
        assertThat(actualMatrix).isEqualTo(MAPPER.valueToTree(expectedMatrixMap(expectedMatrix)));
        assertThat(actualMatrix.get("columns").size())
                .isEqualTo(expectedMatrix.columns().size());
        for (JsonNode row : actualMatrix.get("rows")) {
            assertThat(row.get("cells").size())
                    .isEqualTo(actualMatrix.get("columns").size());
        }

        var checkedNote = labEvents.stream()
                .filter(event -> event.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
        assertThat(checkedNote.className()).isEqualTo(PermissionMatrixLabServiceImpl.class.getName());
        assertThat(checkedNote.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checkedNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checkedNote.status()).isEqualTo(TraceStatus.SUCCESS);
        JsonNode actualCalculations = MAPPER.valueToTree(checkedNote.data().get("calculations"));
        assertThat(actualCalculations).isEqualTo(MAPPER.valueToTree(expectedCalculations));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM role", Long.class))
                .isEqualTo(8L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM permission", Long.class))
                .isEqualTo(14L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM role_permission", Long.class))
                .isEqualTo(47L);
    }

    private static List<Boolean> allTrue(int columns) {
        List<Boolean> cells = new ArrayList<>();
        for (int i = 0; i < columns; i++) {
            cells.add(true);
        }
        return List.copyOf(cells);
    }

    /** Only the three PRODUCT_READ endpoints: GET categories, products and products/{id}. */
    private static List<Boolean> productReadOnly() {
        return List.of(false, true, true, true, false, false, false, false, false);
    }

    private static Calculation integer(String expression, int expected) {
        return new Calculation(expression, "Integer", Integer.toString(expected), Integer.toString(expected), true);
    }

    private static Calculation bool(String expression, boolean expected) {
        return new Calculation(expression, "Boolean", Boolean.toString(expected), Boolean.toString(expected), true);
    }

    private static Calculation rowsChanged(int value) {
        return new Calculation("rows changed by this request", "Integer", Integer.toString(value), "0", value == 0);
    }

    private static Map<String, Object> expectedMatrixMap(Matrix matrix) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", matrix.title());
        map.put("rowHeader", matrix.rowHeader());
        map.put("columns", matrix.columns());
        map.put(
                "rows",
                matrix.rows().stream()
                        .map(row -> {
                            Map<String, Object> rowMap = new LinkedHashMap<>();
                            rowMap.put("label", row.label());
                            rowMap.put("cells", row.cells());
                            return rowMap;
                        })
                        .toList());
        return map;
    }
}
