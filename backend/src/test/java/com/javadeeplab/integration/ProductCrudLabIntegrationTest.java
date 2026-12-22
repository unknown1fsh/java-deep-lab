package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceSummary;
import com.javadeeplab.trace.service.TraceStore;
import com.jayway.jsonpath.JsonPath;

import io.micrometer.tracing.Tracer;
import io.opentelemetry.sdk.trace.export.SpanExporter;

/**
 * Runs the Product CRUD Lab against a real PostgreSQL and checks both the HTTP contract and the trace the
 * Learning Trace Engine produced for it.
 *
 * <p>The database comes from {@link IntegrationDatabase}: Testcontainers by default, the local
 * {@code javadeeplab_test} database with {@code ./mvnw test -Plocal-db}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class ProductCrudLabIntegrationTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private ApplicationContext context;

    /** TE-04: without the "otel" profile the bridge is inert: no-op SDK, no exporter, nothing to connect to. */
    @Test
    void openTelemetryBridgeIsOffByDefault() throws Exception {
        assertThat(context.getBeansOfType(SpanExporter.class)).isEmpty();
        assertThat(context.getBean(Tracer.class).currentSpan()).isNull();
        mvc.perform(get("/api/v1/traces/links"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jaegerTraceUrl").doesNotExist());
        String traceId = mvc.perform(get("/api/v1/products").header("X-Lab-Session", newSession()))
                .andReturn()
                .getResponse()
                .getHeader("X-Trace-Id");
        assertThat(traceId)
                .as("learning traces keep working on their own")
                .matches("[0-9a-f]{32}")
                .isNotEqualTo("0".repeat(32));
    }

    @Test
    void problemDetailsUseTheRequestedLanguage() throws Exception {
        String session = newSession();
        mvc.perform(get("/api/v1/products")
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "tr")
                        .header("X-Lab-Session", session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Kimlik doğrulama gerekli"))
                .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
        assertThat(singleTrace(session))
                .filteredOn(event -> event.eventType() == EventType.HTTP_REQUEST)
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.title()).isEqualTo("GET /api/v1/products");
                    assertThat(event.explanation()).startsWith("Servlet container (Tomcat) isteği kabul etti");
                });
        mvc.perform(get("/api/v1/products").header(HttpHeaders.ACCEPT_LANGUAGE, "de"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"));
        mvc.perform(get("/api/v1/laboratories/missing").param("lang", "tr").header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Kaynak bulunamadı"));
    }

    @Test
    void listingProductsProducesAnObservedTraceDownToSql() throws Exception {
        String session = newSession();

        mvc.perform(get("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer("customer"))
                        .header("X-Lab-Session", session))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.content.length()").value(greaterThanOrEqualTo(12)));

        List<TraceEvent> events = singleTrace(session);
        assertThat(events)
                .filteredOn(event -> event.eventType() == EventType.HTTP_REQUEST)
                .singleElement()
                .satisfies(event -> assertThat(event.explanation()).startsWith("Tomcat accepted the request"));
        // TE-07: the container steps before the first filter come first and are never claimed as observed.
        assertThat(events.subList(0, 2)).allSatisfy(event -> {
            assertThat(event.layer()).isEqualTo(Layer.CONTAINER);
            assertThat(event.observationType()).isEqualTo(ObservationType.SIMULATED);
            assertThat(event.explanation()).startsWith("Simulated step.");
        });
        assertThat(events.get(2).eventType()).isEqualTo(EventType.HTTP_REQUEST);
        assertThat(events)
                .filteredOn(event -> event.layer() == Layer.CONTAINER)
                .hasSize(2)
                .last()
                .satisfies(event -> assertThat(event.data()).containsEntry("workerThread", event.threadName()));
        assertThat(events)
                .extracting(TraceEvent::eventType)
                .contains(
                        EventType.HTTP_REQUEST,
                        EventType.SECURITY,
                        EventType.METHOD_ENTER,
                        EventType.TX_BEGIN,
                        EventType.SQL,
                        EventType.TX_COMMIT,
                        EventType.SERIALIZATION,
                        EventType.HTTP_RESPONSE);
        assertThat(events)
                .filteredOn(e -> e.eventType() == EventType.SQL)
                .allSatisfy(e -> assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED))
                // 12 rows < page size 20: Spring Data knows the total without a COUNT query, so only one SELECT.
                .hasSize(1);
        assertThat(events).extracting(TraceEvent::sequence).isSorted();
    }

    /** TE-08: the trace engine reports its own health to signed-in users. */
    @Test
    void traceEngineMetricsAreExposedThroughActuator() throws Exception {
        String token = bearer("admin");
        mvc.perform(get("/actuator/metrics/lab.trace.events.produced").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").isNumber());
        mvc.perform(get("/actuator/metrics/lab.trace.events.dropped").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableTags[0].tag").value("reason"));
        mvc.perform(get("/actuator/metrics/lab.trace.stream.emitters").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());
    }

    @Test
    void secondPageTriggersTheCountQuery() throws Exception {
        String session = newSession();

        mvc.perform(get("/api/v1/products?size=5&page=1")
                        .header(HttpHeaders.AUTHORIZATION, bearer("customer"))
                        .header("X-Lab-Session", session))
                .andExpect(status().isOk());

        assertThat(singleTrace(session))
                .filteredOn(e -> e.eventType() == EventType.SQL)
                .extracting(TraceEvent::sqlStatement)
                .anySatisfy(sql -> assertThat(sql).startsWith("select count("));
    }

    @Test
    void managerCannotDeleteAndServiceMethodNeverRuns() throws Exception {
        String session = newSession();

        mvc.perform(delete("/api/v1/products/1")
                        .header(HttpHeaders.AUTHORIZATION, bearer("manager"))
                        .header("X-Lab-Session", session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        List<TraceEvent> events = singleTrace(session);
        assertThat(events).noneMatch(e -> e.eventType() == EventType.METHOD_ENTER);
        assertThat(events).noneMatch(e -> e.eventType() == EventType.SQL);
        mvc.perform(get("/api/v1/products/1").header(HttpHeaders.AUTHORIZATION, bearer("customer")))
                .andExpect(status().isOk());
    }

    @Test
    void anonymousRequestIsRejectedWithProblemDetail() throws Exception {
        mvc.perform(get("/api/v1/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    @Test
    void invalidBodyIsRejectedBeforeAnyTransaction() throws Exception {
        String session = newSession();

        mvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer("admin"))
                        .header("X-Lab-Session", session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"bad sku","name":"","price":-1,"currency":"tl","stockQuantity":-1,"categoryId":1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(5));

        List<TraceEvent> events = singleTrace(session);
        assertThat(events)
                .anyMatch(
                        e -> e.eventType() == EventType.VALIDATION && e.title().contains("failed"));
        assertThat(events).noneMatch(e -> e.eventType() == EventType.TX_BEGIN);
    }

    @Test
    void createThenPatchIncrementsVersionAndRejectsStaleUpdates() throws Exception {
        String token = bearer("admin");
        String sku = "JDL-IT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        MvcResult created = mvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Integration Book","price":10.50,"currency":"TRY",
                                 "stockQuantity":3,"categoryId":1}
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        Integer id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mvc.perform(patch("/api/v1/products/" + id)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":12.00,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.price").value(12.00));

        mvc.perform(patch("/api/v1/products/" + id)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":13.00,\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRODUCT_VERSION_CONFLICT"));

        mvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Duplicate","price":1,"currency":"TRY","stockQuantity":1,"categoryId":1}
                                """.formatted(sku)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRODUCT_SKU_ALREADY_EXISTS"));
    }

    /**
     * NEW-01 (#23): the compare scenario. The same price patch on the same row, once through the default
     * {@code Product} mapping and once through the {@code @DynamicUpdate}-annotated {@code DynamicProduct}
     * mapping of the same table. The traces must differ in exactly one visible way: the UPDATE column list.
     */
    @Test
    void dynamicUpdateCompareScenarioWritesOnlyTheDirtyColumns() throws Exception {
        String admin = bearer("admin");
        String manager = bearer("manager");
        String sku = "JDL-DYN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        MvcResult created = mvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Dynamic Compare Book","price":30.00,"currency":"TRY",
                                 "stockQuantity":5,"categoryId":1}
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andReturn();
        Integer id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        // Variant A — default mapping: one cached UPDATE statement that writes every mapped column.
        // Manager writes so the row's updated_by moves away from the creator (admin).
        String fullUpdateSession = newSession();
        mvc.perform(patch("/api/v1/products/" + id)
                        .header(HttpHeaders.AUTHORIZATION, manager)
                        .header("X-Lab-Session", fullUpdateSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":31.00,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        // Variant B — @DynamicUpdate mapping of the same row: only the dirty columns are written.
        // Admin takes over from manager, so updated_by is dirty too — same user twice would leave it out.
        String dynamicUpdateSession = newSession();
        mvc.perform(patch("/api/v1/products/" + id + "/dynamic")
                        .header(HttpHeaders.AUTHORIZATION, admin)
                        .header("X-Lab-Session", dynamicUpdateSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":32.00,\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.price").value(32.00))
                .andExpect(jsonPath("$.updatedBy").value("admin"));

        // Acceptance criterion: the difference between the two UPDATE column lists is explicit.
        assertThat(updateColumnsOf(singleUpdateIn(fullUpdateSession)))
                .containsExactlyInAnyOrder(
                        "category_id",
                        "currency",
                        "description",
                        "name",
                        "price",
                        "sku",
                        "status",
                        "stock_quantity",
                        "updated_at",
                        "updated_by",
                        "version");
        assertThat(updateColumnsOf(singleUpdateIn(dynamicUpdateSession)))
                .containsExactlyInAnyOrder("price", "updated_at", "updated_by", "version");
    }

    @Test
    void loginTraceNeverContainsThePasswordOrToken() throws Exception {
        String session = newSession();
        String password = "DeepLab!2026";

        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .header("X-Lab-Session", session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"customer\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        String traceText = singleTrace(session).toString();
        assertThat(traceText).doesNotContain(password).doesNotContain(token);
    }

    /**
     * TE-02: the export endpoint must hand back the whole stored trace under the documented format —
     * and, because masking happens when an event is recorded (never at export time), an export can
     * only ever contain what the live stream already showed, never the caller's credentials.
     */
    @Test
    void traceExportCarriesEveryStoredEventAndStaysMasked() throws Exception {
        String session = newSession();
        String authorization = bearer("customer");
        MvcResult listed = mvc.perform(get("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .header("X-Lab-Session", session))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Trace-Id"))
                .andReturn();
        String traceId = listed.getResponse().getHeader("X-Trace-Id");
        List<TraceEvent> stored = traceStore.events(traceId).orElseThrow();

        String export = mvc.perform(get("/api/v1/traces/{traceId}/export", traceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.format").value("java-deep-lab-trace/v1"))
                .andExpect(jsonPath("$.summary.traceId").value(traceId))
                .andExpect(jsonPath("$.events.length()").value(stored.size()))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(export).contains("Bearer ***");
        assertThat(export).doesNotContain(authorization.substring("Bearer ".length()));
    }

    /**
     * TE-06: every traced transaction borrows a connection from the Hikari pool and returns it. The
     * acquire event carries the wait time and a pool snapshot; the release event says how long the
     * transaction held the connection — the acceptance criterion of the issue. Hibernate borrows
     * inside {@code doBegin}, before the transaction id is announced, so the acquire cannot name the
     * transaction yet; the release event names it while the transaction is still on the stack.
     */
    @Test
    void connectionPoolCheckoutAndReturnAreTracedPerTransaction() throws Exception {
        String session = newSession();
        mvc.perform(get("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer("customer"))
                        .header("X-Lab-Session", session))
                .andExpect(status().isOk());

        List<TraceEvent> events = singleTrace(session);
        // Exactly one borrow and one return: the second close() (Spring and Hibernate both release
        // the connection) is not recorded.
        List<TraceEvent> poolEvents =
                events.stream().filter(e -> e.layer() == Layer.POOL).toList();
        assertThat(poolEvents).hasSize(2);

        TraceEvent acquire = poolEvents.get(0);
        TraceEvent release = poolEvents.get(1);
        assertThat(acquire.title()).contains("acquired");
        assertThat(release.title()).contains("released");

        // The same connection the SQL statements ran on.
        Object connectionId = acquire.data().get("connectionId");
        assertThat(connectionId).asString().isNotBlank();
        assertThat(release.data()).containsEntry("connectionId", connectionId);
        assertThat(events.stream().filter(e -> e.eventType() == EventType.SQL))
                .extracting(e -> e.data().get("connectionId"))
                .containsOnly(connectionId);

        // Per-transaction linkage: the release names the transaction that held the connection
        // (the borrow happened before the TX id was pushed, so the acquire cannot).
        assertThat(acquire.transactionId()).isNull();
        assertThat(release.transactionId()).startsWith("TX-");
        assertThat(acquire.data()).containsKey("waitMillis");
        assertThat((long) release.data().get("heldMillis")).isGreaterThanOrEqualTo(0);

        // The pool snapshot of a healthy pool: nobody waits, idle connections exist.
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> pool =
                (java.util.Map<String, Object>) acquire.data().get("pool");
        assertThat(pool)
                .containsKey("active")
                .containsKey("idle")
                .containsKey("total")
                .containsKey("awaiting");
    }

    private String bearer(String username) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/demo-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private List<TraceEvent> singleTrace(String session) {
        List<TraceSummary> summaries = traceStore.summaries(session, 10);
        assertThat(summaries).hasSize(1);
        return traceStore.events(summaries.getFirst().traceId()).orElseThrow();
    }

    private String singleUpdateIn(String session) {
        return singleTrace(session).stream()
                .map(TraceEvent::sqlStatement)
                .filter(Objects::nonNull)
                .filter(sql -> sql.startsWith("update product"))
                .findFirst()
                .orElseThrow();
    }

    private static Set<String> updateColumnsOf(String updateSql) {
        int set = updateSql.indexOf(" set ") + " set ".length();
        int where = updateSql.indexOf(" where ");
        assertThat(where).as("UPDATE has a WHERE clause: %s", updateSql).isPositive();
        return Arrays.stream(updateSql.substring(set, where).split(","))
                .map(column -> column.substring(0, column.indexOf('=')))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static String newSession() {
        return "it-" + UUID.randomUUID();
    }
}
