package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.database.lifecycle.service.impl.EntityLifecycleLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/** JPA-01 (#114): the entity lifecycle lab runs without login on PostgreSQL and rolls every experiment back. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class EntityLifecycleLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/lifecycle/";
    private static final String SERVICE_CLASS = EntityLifecycleLabServiceImpl.class.getName();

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
    void persistFlushMakesANewEntityManagedAndAssignsTheIdOnFlush() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "persist-flush")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "entity-lifecycle")
                        .header("X-Lab-Scenario", "persist-flush"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("persist-flush"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "contains before persist", "Boolean", "false", "false"))
                .andExpect(row(1, "contains after persist", "Boolean", "true", "true"))
                .andExpect(row(2, "id after flush is assigned", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        List<TraceEvent> steps = lifecycleEvents(events);
        assertThat(steps).hasSize(3);
        TraceEvent checked = checkedEvent(events);
        assertChecked(checked, "persistFlush", 3);

        List<Map<String, Object>> allSteps = stepRows(steps.get(2));
        assertThat(allSteps).extracting(step -> step.get("operation")).containsExactly("new", "persist", "flush");
        assertThat(allSteps).extracting(step -> step.get("state")).containsExactly("TRANSIENT", "MANAGED", "MANAGED");
        assertThat(allSteps).extracting(step -> step.get("contains")).containsExactly(false, true, true);
        assertThat(allSteps.get(0).get("id")).isNull();
        String id = (String) allSteps.get(2).get("id");
        assertThat(id).isNotBlank();
        // With IDENTITY Hibernate may insert during persist or defer the INSERT to flush; the id is guaranteed at
        // flush.
        assertThat(allSteps.get(1).get("id")).isIn(null, id);

        assertLifecycleNotes(steps, "persistFlush");
        for (int i = 0; i < steps.size(); i++) {
            assertThat(stepRows(steps.get(i))).hasSize(i + 1);
            assertThat(stepRows(steps.get(i)).get(i)).containsEntry("seq", i + 1);
        }
        assertThat(lifecycle(steps.get(0))).containsEntry("current", "TRANSIENT");
        assertThat(lifecycle(steps.get(2))).containsEntry("current", "MANAGED");
        assertThat(steps.get(0).title()).isEqualTo("LabNote lifecycle step 1: new is TRANSIENT (contains=false, id=-)");
        assertThat(steps.get(2).title())
                .isEqualTo("LabNote lifecycle step 3: flush is MANAGED (contains=true, id=" + id + ")");
    }

    @Test
    void detachMergeLosesTheDetachedChangeUntilMergeReturnsAManagedCopy() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "detach-merge")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "entity-lifecycle")
                        .header("X-Lab-Scenario", "detach-merge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("detach-merge"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "title after flush with detached change", "String", "original", "original"))
                .andExpect(row(1, "merge returned a different object", "Boolean", "true", "true"))
                .andExpect(row(2, "persistence context contains merge result", "Boolean", "true", "true"))
                .andExpect(row(3, "persistence context contains detached instance", "Boolean", "false", "false"))
                .andExpect(row(4, "title after merge flush and clear", "String", "changed", "changed"));

        List<TraceEvent> events = labEvents(session);
        List<TraceEvent> steps = lifecycleEvents(events);
        assertThat(steps).hasSize(12);
        assertChecked(checkedEvent(events), "detachMerge", 5);

        List<Map<String, Object>> allSteps = stepRows(steps.get(11));
        assertThat(allSteps)
                .extracting(step -> step.get("operation"))
                .containsExactly(
                        "new", "persist", "flush", "detach", "change", "flush", "clear", "find", "merge", "flush",
                        "clear", "find");
        assertThat(allSteps)
                .extracting(step -> step.get("state"))
                .containsExactly(
                        "TRANSIENT",
                        "MANAGED",
                        "MANAGED",
                        "DETACHED",
                        "DETACHED",
                        "DETACHED",
                        "DETACHED",
                        "MANAGED",
                        "MANAGED",
                        "MANAGED",
                        "DETACHED",
                        "MANAGED");
        assertThat(allSteps)
                .extracting(step -> step.get("contains"))
                .containsExactly(false, true, true, false, false, false, false, true, true, true, false, true);
        assertThat(allSteps.get(0).get("id")).isNull();
        String id = (String) allSteps.get(2).get("id");
        assertThat(id).isNotBlank();
        assertThat(allSteps.subList(1, 12))
                .allSatisfy(step -> assertThat(step.get("id")).isEqualTo(id));
        assertThat(lifecycle(steps.get(11))).containsEntry("current", "MANAGED");
        assertThat(lifecycle(steps.get(5))).containsEntry("current", "DETACHED");

        assertLifecycleNotes(steps, "detachMerge");
        for (int i = 0; i < steps.size(); i++) {
            assertThat(stepRows(steps.get(i))).hasSize(i + 1);
            assertThat(stepRows(steps.get(i)).get(i)).containsEntry("seq", i + 1);
        }
    }

    @Test
    void dirtyCheckingFlushesAManagedChangeWithoutSave() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "dirty-checking")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "entity-lifecycle")
                        .header("X-Lab-Scenario", "dirty-checking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("dirty-checking"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "version after persist and flush", "Integer", "0", "0"))
                .andExpect(row(1, "version after managed change flush", "Integer", "1", "1"))
                .andExpect(row(2, "title after managed change flush", "String", "changed", "changed"));

        List<TraceEvent> events = labEvents(session);
        List<TraceEvent> steps = lifecycleEvents(events);
        assertThat(steps).hasSize(5);
        assertChecked(checkedEvent(events), "dirtyChecking", 3);

        List<Map<String, Object>> allSteps = stepRows(steps.get(4));
        assertThat(allSteps)
                .extracting(step -> step.get("operation"))
                .containsExactly("new", "persist", "flush", "change", "flush");
        assertThat(allSteps)
                .extracting(step -> step.get("state"))
                .containsExactly("TRANSIENT", "MANAGED", "MANAGED", "MANAGED", "MANAGED");
        assertThat(allSteps).extracting(step -> step.get("contains")).containsExactly(false, true, true, true, true);
        assertThat(allSteps.get(0).get("id")).isNull();
        String id = (String) allSteps.get(4).get("id");
        assertThat(id).isNotBlank();
        assertThat(allSteps.subList(2, 5))
                .allSatisfy(step -> assertThat(step.get("id")).isEqualTo(id));
        assertThat(lifecycle(steps.get(4))).containsEntry("current", "MANAGED");

        assertLifecycleNotes(steps, "dirtyChecking");
        for (int i = 0; i < steps.size(); i++) {
            assertThat(stepRows(steps.get(i))).hasSize(i + 1);
            assertThat(stepRows(steps.get(i)).get(i)).containsEntry("seq", i + 1);
        }
    }

    @Test
    void removeSchedulesADeleteAndFindReturnsNullAfterFlush() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "remove")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "entity-lifecycle")
                        .header("X-Lab-Scenario", "remove"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("remove"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(row(0, "contains after remove", "Boolean", "false", "false"))
                .andExpect(row(1, "find after flush returned null", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        List<TraceEvent> steps = lifecycleEvents(events);
        assertThat(steps).hasSize(6);
        assertChecked(checkedEvent(events), "remove", 2);

        List<Map<String, Object>> allSteps = stepRows(steps.get(5));
        assertThat(allSteps)
                .extracting(step -> step.get("operation"))
                .containsExactly("new", "persist", "flush", "remove", "flush", "find");
        assertThat(allSteps)
                .extracting(step -> step.get("state"))
                .containsExactly("TRANSIENT", "MANAGED", "MANAGED", "REMOVED", "REMOVED", "REMOVED");
        assertThat(allSteps)
                .extracting(step -> step.get("contains"))
                .containsExactly(false, true, true, false, false, false);
        assertThat(allSteps.get(0).get("id")).isNull();
        String id = (String) allSteps.get(4).get("id");
        assertThat(id).isNotBlank();
        assertThat(allSteps.subList(2, 5))
                .allSatisfy(step -> assertThat(step.get("id")).isEqualTo(id));
        assertThat(allSteps.get(5).get("id")).isNull();
        assertThat((String) allSteps.get(5).get("note")).contains("null");
        assertThat(lifecycle(steps.get(5))).containsEntry("current", "REMOVED");

        assertLifecycleNotes(steps, "remove");
        for (int i = 0; i < steps.size(); i++) {
            assertThat(stepRows(steps.get(i))).hasSize(i + 1);
            assertThat(stepRows(steps.get(i)).get(i)).containsEntry("seq", i + 1);
        }
    }

    @Test
    void noLabNoteRowRemainsAfterAllFourExperiments() throws Exception {
        for (String experiment : List.of("persist-flush", "detach-merge", "dirty-checking", "remove")) {
            mvc.perform(get(BASE + experiment)
                            .header("X-Lab-Session", session())
                            .header("X-Lab-Id", "entity-lifecycle")
                            .header("X-Lab-Scenario", experiment))
                    .andExpect(status().isOk());
        }
        Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM lab_jpa_note", Long.class);
        assertThat(count).isZero();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "pattern-regex")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/entity-lifecycle"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("entity-lifecycle"))
                .andExpect(jsonPath("$.title").value("Entity Lifecycle Lab"))
                .andExpect(jsonPath("$.scenarios[0].title").value("persist makes a new entity managed"))
                .andExpect(jsonPath("$.scenarios[1].title").value("A detached change is lost until merge"))
                .andExpect(jsonPath("$.scenarios[2].title").value("A managed change is flushed without save"))
                .andExpect(jsonPath("$.scenarios[3].title").value("remove schedules a DELETE"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("lifecycle-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/entity-lifecycle").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Entity Yaşam Döngüsü Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("persist yeni bir entity değerini managed yapar"))
                .andExpect(
                        jsonPath("$.scenarios[1].title").value("Detached bir değişiklik merge edilene kadar kaybolur"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Managed bir değişiklik save olmadan flush edilir"))
                .andExpect(jsonPath("$.scenarios[3].title").value("remove bir DELETE planlar"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].title").value("Database & Transactions"))
                .andExpect(jsonPath("$.groups[9].modules[0].id").value("jpa-lifecycle"))
                .andExpect(jsonPath("$.groups[9].modules[0].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[0].laboratoryIds[0]").value("entity-lifecycle"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].title").value("Veritabanı ve Transaction'lar"));
    }

    private static void assertLifecycleNotes(List<TraceEvent> steps, String methodName) {
        for (TraceEvent event : steps) {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(SERVICE_CLASS);
            assertThat(event.methodName()).isEqualTo(methodName);
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(event.title()).isNotBlank();
            assertThat(event.explanation()).isNotBlank();
            assertThat(event.data()).containsOnlyKeys("lifecycle");
            Map<String, Object> lifecycle = lifecycle(event);
            assertThat(lifecycle).containsOnlyKeys("entity", "steps", "current");
            assertThat(lifecycle).containsEntry("entity", "LabNote");
            assertThat(lifecycle.get("current"))
                    .isEqualTo(stepRows(event).get(stepRows(event).size() - 1).get("state"));
            assertThat(stepRows(event))
                    .allSatisfy(step ->
                            assertThat(step).containsOnlyKeys("seq", "operation", "state", "contains", "id", "note"));
        }
    }

    private static void assertChecked(TraceEvent checked, String methodName, int calculations) {
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + calculations + " entity lifecycle facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(calculations).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    private static String session() {
        return "tab-" + UUID.randomUUID().toString().replace("-", "");
    }

    private static org.springframework.test.web.servlet.ResultMatcher row(
            int index, String expression, String type, String value, String expected) {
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

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("lifecycle") || e.data().containsKey("calculations")))
                .toList();
    }

    private static List<TraceEvent> lifecycleEvents(List<TraceEvent> events) {
        return events.stream().filter(e -> e.data().containsKey("lifecycle")).toList();
    }

    private static TraceEvent checkedEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> lifecycle(TraceEvent event) {
        return (Map<String, Object>) event.data().get("lifecycle");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> stepRows(TraceEvent event) {
        return (List<Map<String, Object>>) lifecycle(event).get("steps");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
