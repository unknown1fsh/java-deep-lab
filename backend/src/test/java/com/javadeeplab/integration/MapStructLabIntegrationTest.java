package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.ecommerce.product.mapper.ProductMapper;
import com.javadeeplab.ecommerce.product.mapper.ProductMapperImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** MAP-01 (#110): the MapStruct generated code lab runs without login and records OBSERVED mapping steps and facts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class MapStructLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/spring-core/mapping/";
    private static final String GENERATED_CLASS = "com.javadeeplab.ecommerce.product.mapper.ProductMapperImpl";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void generatedImplementationObservesThePlainGeneratedClass() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "generated-implementation")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "mapstruct-generated")
                        .header("X-Lab-Scenario", "generated-implementation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("generated-implementation"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(
                        0, "generated target class simple name", "String", "ProductMapperImpl", "ProductMapperImpl"))
                .andExpect(row(1, "AopUtils.isAopProxy(generated target)", "Boolean", "false", "false"))
                .andExpect(row(2, "bean class implements ProductMapper", "Boolean", "true", "true"))
                .andExpect(row(3, "generated source has no java.lang.reflect", "Boolean", "true", "true"))
                .andExpect(row(4, "generated source has a null check", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent mapping = mappingEvent(events);
        assertThat(mapping.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(mapping.className()).isEqualTo(GENERATED_CLASS);
        assertThat(mapping.methodName()).isEqualTo("toResponse");
        assertThat(mapping.title()).isEqualTo("The mapper bean is a generated class: ProductMapperImpl");
        assertThat(mapping.data()).containsOnlyKeys("mapping");
        assertThat(mappingRows(mapping)).hasSize(1).allSatisfy(step -> {
            assertThat(step).containsOnlyKeys("step", "method", "input", "output");
            assertThat(step).containsEntry("method", "toResponse");
        });
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 5 mapping facts; 0 differ from the observed mappings");
        assertThat(calculationRows(checked)).hasSize(5).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void updateVsPatchCopiesNullOnUpdateAndKeepsTheValueOnPatch() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "update-vs-patch")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "mapstruct-generated")
                        .header("X-Lab-Scenario", "update-vs-patch"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("update-vs-patch"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(row(0, "description after updateEntity", "String", "null", "null"))
                .andExpect(row(1, "description after patchEntity", "String", "original", "original"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent mapping = mappingEvent(events);
        assertThat(mapping.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(mapping.className()).isEqualTo(GENERATED_CLASS);
        assertThat(mapping.methodName()).isEqualTo("patchEntity");
        assertThat(mapping.title())
                .isEqualTo("updateEntity: description after mapping is null; patchEntity: description is original");
        assertThat(mappingRows(mapping))
                .hasSize(2)
                .extracting(step -> step.get("method"))
                .containsExactly("updateEntity", "patchEntity");
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 2 mapping facts; 0 differ from the observed mappings");
        assertThat(calculationRows(checked)).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void ignoredTargetsKeepTheirValueAndDefaultStatusToDraft() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "ignored-targets")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "mapstruct-generated")
                        .header("X-Lab-Scenario", "ignored-targets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("ignored-targets"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "sku after updateEntity", "String", "SKU-1", "SKU-1"))
                .andExpect(row(1, "status after toEntity with null request status", "String", "DRAFT", "DRAFT"))
                .andExpect(row(2, "category after toEntity", "String", "null", "null"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent mapping = mappingEvent(events);
        assertThat(mapping.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(mapping.className()).isEqualTo(GENERATED_CLASS);
        assertThat(mapping.methodName()).isEqualTo("updateEntity");
        assertThat(mapping.title())
                .isEqualTo("Ignored targets keep their value: sku is SKU-1, status defaults to DRAFT");
        assertThat(mappingRows(mapping))
                .hasSize(2)
                .extracting(step -> step.get("method"))
                .containsExactly("updateEntity", "toEntity");
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 3 mapping facts; 0 differ from the observed mappings");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "reflection-mapper")).andExpect(status().isNotFound());
    }

    @Test
    void theMapperBeanIsTheGeneratedClassBehindTheTracingProxy() {
        ProductMapper bean = applicationContext.getBean(ProductMapper.class);

        assertThat(AopUtils.getTargetClass(bean)).isEqualTo(ProductMapperImpl.class);
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderSpringCore() throws Exception {
        mvc.perform(get("/api/v1/laboratories/mapstruct-generated"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("mapstruct-generated"))
                .andExpect(jsonPath("$.title").value("MapStruct Generated Code Lab"))
                .andExpect(jsonPath("$.scenarios[0].title").value("The mapper bean is a generated class"))
                .andExpect(
                        jsonPath("$.scenarios[1].title").value("updateEntity copies null, patchEntity keeps the value"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Ignored targets keep their value"))
                .andExpect(jsonPath("$.visualizations.length()").value(4))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[2]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[3]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/mapstruct-generated").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("MapStruct Üretilmiş Kod Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Mapper beani üretilmiş bir sınıftır"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("updateEntity null değerini kopyalar, patchEntity değeri korur"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Yok sayılan hedefler değerini korur"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[2].id").value("spring"))
                .andExpect(jsonPath("$.groups[2].modules[0].id").value("spring-core"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[0]").value("bean-graph"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[1]").value("self-invocation"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[2]").value("mapstruct-generated"));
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
                        && (e.data().containsKey("mapping") || e.data().containsKey("calculations")))
                .toList();
    }

    private static TraceEvent mappingEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("mapping"))
                .findFirst()
                .orElseThrow();
    }

    private static TraceEvent calculationsEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mappingRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("mapping");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
