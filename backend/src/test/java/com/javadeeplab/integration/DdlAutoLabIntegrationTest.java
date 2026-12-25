package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultMatcher;

import com.javadeeplab.database.ddl.model.mapping.LabDdlCustomer;
import com.javadeeplab.database.ddl.model.mapping.LabDdlCustomerRenamed;
import com.javadeeplab.database.ddl.model.mapping.LabDdlCustomerWithNickname;
import com.javadeeplab.database.ddl.service.impl.DdlAutoLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;

/**
 * NEW-03 (#140): the ddl-auto lab runs on the read-only Flyway V14 table {@code lab_ddl_customer} with the application
 * property {@code spring.jpa.hibernate.ddl-auto} still {@code validate} and Flyway still migrating. The lab's plain POJO
 * must not be part of the main EntityManagerFactory metamodel, Hibernate 7.4 must generate update DDL only as a script,
 * {@code flyway-conflict} must apply DDL only inside a rolled-back transaction and get SQLSTATE 42701 for the duplicate
 * Flyway ALTER, {@code validate} must throw SchemaManagementException for the missing nickname but pass the v4 length
 * change while update emits an ALTER COLUMN statement, and every experiment must leave the table's columns exactly
 * {@code id} and {@code name} with the seeds Ada and Linus untouched.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class DdlAutoLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/ddl-auto/";
    private static final String LAB_ID = "ddl-auto";
    private static final String SERVICE_CLASS = DdlAutoLabServiceImpl.class.getName();
    private static final List<String> SLUGS = List.of("update-script", "rename-trap", "flyway-conflict", "validate");
    private static final List<String> V14_COLUMNS = List.of("id", "name");
    private static final String COLUMNS_SQL = "SELECT column_name FROM information_schema.columns"
            + " WHERE table_schema = current_schema() AND table_name = 'lab_ddl_customer' ORDER BY ordinal_position";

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

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private Environment environment;

    @Test
    @Timeout(30)
    void appKeepsValidateAndTheMainMetamodelDoesNotContainTheLabPojo() {
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(environment.getProperty("spring.jpa.open-in-view", Boolean.class))
                .isFalse();
        List<Class<?>> entityClasses = entityManagerFactory.getMetamodel().getEntities().stream()
                .<Class<?>>map(EntityType::getJavaType)
                .toList();
        assertThat(entityClasses)
                .doesNotContain(LabDdlCustomer.class, LabDdlCustomerWithNickname.class, LabDdlCustomerRenamed.class);
        assertThat(entityClasses).noneMatch(type -> type.getName().startsWith("com.javadeeplab.database.ddl."));
        assertThat(tableColumns()).containsExactlyElementsOf(V14_COLUMNS);
        assertThat(jdbcTemplate.queryForList("SELECT id FROM lab_ddl_customer ORDER BY id", Long.class))
                .containsExactly(1L, 2L);
        assertThat(jdbcTemplate.queryForList("SELECT name FROM lab_ddl_customer ORDER BY id", String.class))
                .containsExactly("Ada", "Linus");
    }

    @Test
    @Timeout(30)
    void updateScriptGeneratesOneAddColumnStatementWithoutExecutingIt() throws Exception {
        String session = session();
        mvc.perform(experiment("update-script", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("update-script"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "update statements", "Integer", "1", "1"))
                .andExpect(row(1, "statement adds column nickname", "Boolean", "true", "true"))
                .andExpect(row(2, "statement drops or alters anything", "Boolean", "false", "false"))
                .andExpect(row(3, "schema unchanged after request", "Boolean", "true", "true"));
        assertV14Columns();

        List<TraceEvent> events = assertExperimentNotes(session, "updateScript", 2, 4);
        TraceEvent script = events.get(0);
        assertThat(script.title())
                .isEqualTo("Hibernate update script for labs-ddl/customer-v2-nickname.orm.xml:"
                        + " 1 statement(s) generated, none executed against the database");
        assertThat(script.data())
                .containsOnlyKeys("step", "experiment", "mapping", "sqlStatements", "statements", "script", "columns")
                .containsEntry("step", "script")
                .containsEntry("experiment", "update-script")
                .containsEntry("mapping", "labs-ddl/customer-v2-nickname.orm.xml")
                .containsEntry("sqlStatements", 1)
                .containsEntry("columns", V14_COLUMNS);
        String scriptText = (String) script.data().get("script");
        assertThat(scriptText.toLowerCase(Locale.ROOT).replaceAll("\\s+", " "))
                .contains("alter table")
                .contains("lab_ddl_customer")
                .contains("add column nickname varchar(60)");
        assertThat(statements(script)).hasSize(1);
        assertThat(statement(script, 0).toLowerCase(Locale.ROOT).replaceAll("\\s+", " "))
                .isEqualTo("alter table if exists lab_ddl_customer add column nickname varchar(60)");
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void renameTrapAddsFullNameNotNullAndNeverDropsName() throws Exception {
        String session = session();
        mvc.perform(experiment("rename-trap", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("rename-trap"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "adds column full_name", "Boolean", "true", "true"))
                .andExpect(row(1, "drops column name", "Boolean", "false", "false"))
                .andExpect(row(2, "statement adds NOT NULL full_name", "Boolean", "true", "true"))
                .andExpect(row(3, "schema unchanged after request", "Boolean", "true", "true"));
        assertV14Columns();

        List<TraceEvent> events = assertExperimentNotes(session, "renameTrap", 2, 4);
        TraceEvent script = events.get(0);
        assertThat(script.title())
                .isEqualTo("Hibernate update script for labs-ddl/customer-v3-renamed.orm.xml:"
                        + " 1 statement(s) generated, none executed against the database");
        assertThat(script.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "mapping",
                        "sqlStatements",
                        "statements",
                        "script",
                        "addsNotNullFullName",
                        "dropsColumnName",
                        "columns")
                .containsEntry("step", "script")
                .containsEntry("experiment", "rename-trap")
                .containsEntry("mapping", "labs-ddl/customer-v3-renamed.orm.xml")
                .containsEntry("sqlStatements", 1)
                .containsEntry("addsNotNullFullName", true)
                .containsEntry("dropsColumnName", false)
                .containsEntry("columns", V14_COLUMNS);
        assertThat(statements(script)).hasSize(1);
        String normalized = statement(script, 0).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        assertThat(normalized)
                .startsWith("alter table if exists lab_ddl_customer add column full_name ")
                .contains("not null")
                .doesNotContain("drop")
                .doesNotContain("rename");
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void flywayConflictHits42701InARolledBackTransaction() throws Exception {
        String session = session();
        mvc.perform(experiment("flyway-conflict", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("flyway-conflict"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "update DDL applied in tx", "Boolean", "true", "true"))
                .andExpect(row(1, "flyway ALTER SQLSTATE", "String", "42701", "42701"))
                .andExpect(row(2, "history rows mentioning nickname", "Integer", "0", "0"))
                .andExpect(row(3, "schema unchanged after request", "Boolean", "true", "true"));
        assertV14Columns();

        List<TraceEvent> events = assertExperimentNotes(session, "flywayConflict", 3, 4);
        TraceEvent script = events.get(0);
        assertThat(script.data()).containsEntry("step", "script").containsEntry("sqlStatements", 1);

        TraceEvent conflict = events.get(1);
        assertThat(conflict.title())
                .isEqualTo("Hibernate update DDL applied inside a transaction, then the Flyway-style ALTER"
                        + " failed with SQLSTATE 42701; the transaction was rolled back");
        assertThat(conflict.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "updateDdlAppliedInTx",
                        "flywaySqlState",
                        "historyRowsMentioningNickname",
                        "rolledBack")
                .containsEntry("step", "conflict")
                .containsEntry("experiment", "flyway-conflict")
                .containsEntry("updateDdlAppliedInTx", true)
                .containsEntry("flywaySqlState", "42701")
                .containsEntry("historyRowsMentioningNickname", 0)
                .containsEntry("rolledBack", true);
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void validateCatchesNicknameButNotLengthChangeWhileUpdateEmitsStatement() throws Exception {
        String session = session();
        mvc.perform(experiment("validate", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("validate"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(
                        0, "validate exception", "String", "SchemaManagementException", "SchemaManagementException"))
                .andExpect(row(1, "message mentions nickname", "Boolean", "true", "true"))
                .andExpect(row(2, "validate catches length change", "Boolean", "false", "false"))
                .andExpect(row(3, "update emits statement for length change", "Boolean", "true", "true"))
                .andExpect(row(4, "schema unchanged after request", "Boolean", "true", "true"));
        assertV14Columns();

        List<TraceEvent> events = assertExperimentNotes(session, "validate", 2, 5);
        TraceEvent validate = events.get(0);
        assertThat(validate.title())
                .isEqualTo("Hibernate validate with mapping v2 raised SchemaManagementException;"
                        + " validate with mapping v4 (name length 100) caught the length change: false");
        assertThat(validate.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "mapping",
                        "validateException",
                        "validateMessage",
                        "lengthMapping",
                        "lengthValidateException",
                        "lengthValidateMessage",
                        "lengthUpdateStatements",
                        "lengthUpdateScript",
                        "columns")
                .containsEntry("step", "validate")
                .containsEntry("experiment", "validate")
                .containsEntry("mapping", "labs-ddl/customer-v2-nickname.orm.xml")
                .containsEntry("validateException", "SchemaManagementException")
                .containsEntry("lengthMapping", "labs-ddl/customer-v4-longer.orm.xml")
                .containsEntry("lengthValidateException", "none")
                .containsEntry("lengthUpdateStatements", 1)
                .containsEntry("columns", V14_COLUMNS);
        assertThat(((String) validate.data().get("validateMessage")).toLowerCase(Locale.ROOT))
                .contains("nickname");
        assertThat(((String) validate.data().get("lengthUpdateScript"))
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("\\s+", " "))
                .contains("alter table")
                .contains("lab_ddl_customer")
                .contains("alter column name set data type varchar(100)");
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(90)
    void everyExperimentLeavesTheV14SchemaAndSeedsUntouched() throws Exception {
        for (String slug : SLUGS) {
            mvc.perform(experiment(slug, session())).andExpect(status().isOk());
            assertV14Columns();
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_ddl_customer", Long.class))
                    .isEqualTo(2L);
            assertThat(jdbcTemplate.queryForList("SELECT id FROM lab_ddl_customer ORDER BY id", Long.class))
                    .containsExactly(1L, 2L);
            assertThat(jdbcTemplate.queryForList("SELECT name FROM lab_ddl_customer ORDER BY id", String.class))
                    .containsExactly("Ada", "Linus");
        }
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema()"
                                + " AND table_name = 'lab_ddl_customer' AND column_name = 'nickname'",
                        Long.class))
                .isZero();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "ddl-auto-sometimes")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/ddl-auto"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ddl-auto"))
                .andExpect(jsonPath("$.title").value("ddl-auto Lab"))
                .andExpect(jsonPath("$.description").value(Matchers.hasLength(Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios.length()").value(4))
                .andExpect(jsonPath("$.scenarios[0].id").value("update-script"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[1].id").value("rename-trap"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[2].id").value("flyway-conflict"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[3].id").value("validate"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("FIX"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/ddl-auto").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("ddl-auto Labı"))
                .andExpect(jsonPath("$.description").value(Matchers.hasLength(Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("update-script: Hibernate tek bir ADD COLUMN nickname ifadesini script olarak"
                                + " üretir ve hiçbir şey çalıştırmaz"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("rename-trap: update full_name NOT NULL sütununu ekler ve eski name sütununu"
                                + " hiçbir zaman düşürmez"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("validate: SchemaManagementException eksik nickname sütununu yakalar ama 40"
                                + " değerinden 100 değerine uzunluk değişimini yakalamaz"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[12].id").value("jpa-ddl-auto"))
                .andExpect(jsonPath("$.groups[9].modules[12].title").value("Hibernate ddl-auto"))
                .andExpect(jsonPath("$.groups[9].modules[12].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[12].laboratoryIds[0]").value("ddl-auto"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[12].title").value("Hibernate ddl-auto"))
                .andExpect(jsonPath("$.groups[9].modules[12].description")
                        .value("Hibernate ddl-auto=update ve Flyway karşılaştırması: sütun ekleyen ya da değiştiren"
                                + " update scriptleri, geri alınan transaction içinde yinelenen sütun çakışması"
                                + " 42701 ve validate ayarının PostgreSQL üzerinde gerçekte neyi yakaladığı"));
    }

    private List<String> tableColumns() {
        return jdbcTemplate.queryForList(COLUMNS_SQL, String.class);
    }

    private void assertV14Columns() {
        assertThat(tableColumns()).containsExactlyElementsOf(V14_COLUMNS);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema()"
                                + " AND table_name = 'lab_ddl_customer'",
                        Long.class))
                .isEqualTo(2L);
    }

    /**
     * Asserts the OBSERVED step notes and the final checked note of one experiment and returns them in order: the first
     * {@code steps} notes carry a {@code step} key, the last note carries only {@code calculations}.
     */
    private List<TraceEvent> assertExperimentNotes(String session, String methodName, int total, int calculations) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(total);
        for (int i = 0; i < total - 1; i++) {
            TraceEvent step = events.get(i);
            assertThat(step.eventType()).isEqualTo(EventType.NOTE);
            assertThat(step.layer()).isEqualTo(Layer.SERVICE);
            assertThat(step.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(step.className()).isEqualTo(SERVICE_CLASS);
            assertThat(step.methodName()).isEqualTo(methodName);
            assertThat(step.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(step.title()).isNotBlank();
            assertThat(step.explanation()).isNotBlank();
            assertThat(step.data()).containsKey("step");
        }
        TraceEvent checked = events.get(total - 1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + calculations + " ddl-auto facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(calculations);
        return events;
    }

    private List<TraceEvent> checkedEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
    }

    private void assertAllCalculationsExact(String session) {
        List<TraceEvent> checked = checkedEvents(session);
        assertThat(checked).hasSize(1);
        for (TraceEvent event : checked) {
            assertThat(calculationRows(event)).isNotEmpty().allSatisfy(row -> {
                assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
                assertThat(row).containsEntry("exact", true);
                assertThat(row.get("value")).isEqualTo(row.get("expected"));
            });
        }
    }

    private static RequestBuilder experiment(String slug, String session) {
        return get(BASE + slug)
                .header("X-Lab-Session", session)
                .header("X-Lab-Id", LAB_ID)
                .header("X-Lab-Scenario", slug);
    }

    private static ResultMatcher row(int index, String expression, String type, String value, String expected) {
        return result -> {
            jsonPath("$.calculations[" + index + "].expression")
                    .value(expression)
                    .match(result);
            jsonPath("$.calculations[" + index + "].type").value(type).match(result);
            jsonPath("$.calculations[" + index + "].value").value(value).match(result);
            jsonPath("$.calculations[" + index + "].expected").value(expected).match(result);
            jsonPath("$.calculations[" + index + "].exact").value(true).match(result);
        };
    }

    private static String session() {
        return "ddl-auto-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("step") || e.data().containsKey("calculations")))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> statements(TraceEvent event) {
        return (List<String>) event.data().get("statements");
    }

    private static String statement(TraceEvent event, int index) {
        return statements(event).get(index);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
