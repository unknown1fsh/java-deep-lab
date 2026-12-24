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
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.AopConfig;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.AuditAspect;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.CountingTransactionManager;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.GreetingService;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.Recorder;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** AOP-01 (#108): the self-invocation trap lab runs without login and records OBSERVED call steps and facts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class SelfInvocationLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/spring-core/aop/";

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
    void externalCallRunsTheAdviceThroughTheProxy() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "external-call")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "self-invocation")
                        .header("X-Lab-Scenario", "external-call"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("external-call"))
                .andExpect(jsonPath("$.calls.length()").value(4))
                .andExpect(jsonPath("$.calls[0].seq").value(1))
                .andExpect(jsonPath("$.calls[0].from").value("caller"))
                .andExpect(jsonPath("$.calls[0].to").value("proxy"))
                .andExpect(jsonPath("$.calls[1].from").value("proxy"))
                .andExpect(jsonPath("$.calls[1].to").value("advice"))
                .andExpect(jsonPath("$.calls[2].from").value("advice"))
                .andExpect(jsonPath("$.calls[2].to").value("target.inner"))
                .andExpect(jsonPath("$.calls[3].from").value("target.inner"))
                .andExpect(jsonPath("$.calls[3].to").value("advice"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "bean is an AOP proxy", "Boolean", "true", "true"))
                .andExpect(row(1, "bean is a CGLIB proxy", "Boolean", "true", "true"))
                .andExpect(row(2, "advice runs on a call through the proxy", "Integer", "1", "1"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent callsEvent = callsEvent(events);
        assertThat(callsEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(callsEvent.title()).isEqualTo("Call through the proxy: advice ran 1 time(s)");
        assertThat(callsEvent.data()).containsOnlyKeys("calls");
        assertThat(callRows(callsEvent))
                .hasSize(4)
                .allSatisfy(call -> assertThat(call).containsOnlyKeys("seq", "from", "to", "note"));
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 3 AOP facts; 0 differ from the observed calls");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void selfInvocationSkipsTheAdviceButStillExecutesInner() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "self-invocation")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "self-invocation")
                        .header("X-Lab-Scenario", "self-invocation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("self-invocation"))
                .andExpect(jsonPath("$.calls.length()").value(5))
                .andExpect(jsonPath("$.calls[0].from").value("caller"))
                .andExpect(jsonPath("$.calls[0].to").value("proxy"))
                .andExpect(jsonPath("$.calls[1].from").value("proxy"))
                .andExpect(jsonPath("$.calls[1].to").value("target.outer"))
                .andExpect(jsonPath("$.calls[2].from").value("target.outer"))
                .andExpect(jsonPath("$.calls[2].to").value("target.inner"))
                .andExpect(jsonPath("$.calls[3].from").value("target.inner"))
                .andExpect(jsonPath("$.calls[3].to").value("target.outer"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(row(0, "advice runs for this.inner()", "Integer", "0", "0"))
                .andExpect(row(1, "inner() still executed", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent callsEvent = callsEvent(events);
        assertThat(callsEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(callsEvent.title()).isEqualTo("this.inner() call: advice ran 0 time(s); inner() executed 1 time(s)");
        assertThat(callRows(callsEvent)).hasSize(5);
        assertThat(callRows(callsEvent))
                .noneMatch(call -> "advice".equals(call.get("from")) || "advice".equals(call.get("to")));
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 2 AOP facts; 0 differ from the observed calls");
        assertThat(calculationRows(checked)).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void selfInjectionFixCallsInnerThroughTheSelfProxy() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "self-injection-fix")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "self-invocation")
                        .header("X-Lab-Scenario", "self-injection-fix"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("self-injection-fix"))
                .andExpect(jsonPath("$.calls.length()").value(8))
                .andExpect(jsonPath("$.calls[2].from").value("target.outer"))
                .andExpect(jsonPath("$.calls[2].to").value("proxy"))
                .andExpect(jsonPath("$.calls[3].from").value("proxy"))
                .andExpect(jsonPath("$.calls[3].to").value("advice"))
                .andExpect(jsonPath("$.calls[4].from").value("advice"))
                .andExpect(jsonPath("$.calls[4].to").value("target.inner"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(row(0, "advice runs when inner() is called through the self proxy", "Integer", "1", "1"))
                .andExpect(row(1, "inner() still executed", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent callsEvent = callsEvent(events);
        assertThat(callsEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(callsEvent.title()).isEqualTo("Self proxy call: advice ran 1 time(s)");
        assertThat(callRows(callsEvent)).hasSize(8);
        assertThat(callRows(callsEvent).get(2).get("note").toString()).contains("ObjectProvider");
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 2 AOP facts; 0 differ from the observed calls");
        assertThat(calculationRows(checked)).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void transactionalSelfInvocationOpensNoTransactionUntilCalledThroughTheProxy() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "transactional-self-invocation")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "self-invocation")
                        .header("X-Lab-Scenario", "transactional-self-invocation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("transactional-self-invocation"))
                .andExpect(jsonPath("$.calls.length()").value(16))
                .andExpect(jsonPath("$.calls[0].from").value("caller"))
                .andExpect(jsonPath("$.calls[0].to").value("proxy"))
                .andExpect(jsonPath("$.calls[5].from").value("caller"))
                .andExpect(jsonPath("$.calls[5].to").value("proxy"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "transactions begun by outerTx()", "Integer", "0", "0"))
                .andExpect(row(1, "transaction active inside self-invoked innerTx()", "Boolean", "false", "false"))
                .andExpect(row(2, "transactions begun by outerTxViaProxy()", "Integer", "1", "1"))
                .andExpect(row(3, "transaction active inside proxied innerTx()", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent callsEvent = callsEvent(events);
        assertThat(callsEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(callsEvent.title())
                .isEqualTo("@Transactional self-invocation: 0 transaction(s) for outerTx(), 1 through the proxy");
        List<Map<String, Object>> calls = callRows(callsEvent);
        assertThat(calls).hasSize(16);
        assertThat(calls)
                .filteredOn(call -> "txManager".equals(call.get("from")))
                .hasSize(2);
        assertThat(calls)
                .filteredOn(call -> call.get("note").toString().contains("doBegin()"))
                .singleElement()
                .satisfies(call -> {
                    assertThat(call).containsEntry("from", "txManager").containsEntry("to", "advice");
                    assertThat(call.get("note").toString()).contains("transaction #1");
                });
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 4 AOP facts; 0 differ from the observed calls");
        assertThat(calculationRows(checked)).hasSize(4).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "private-method")).andExpect(status().isNotFound());
    }

    @Test
    void demoBeansAreNotInTheMainApplicationContext() {
        assertThat(applicationContext.getBeanNamesForType(GreetingService.class))
                .isEmpty();
        assertThat(applicationContext.getBeanNamesForType(Recorder.class)).isEmpty();
        assertThat(applicationContext.getBeanNamesForType(AuditAspect.class)).isEmpty();
        assertThat(applicationContext.getBeanNamesForType(CountingTransactionManager.class))
                .isEmpty();
        assertThat(applicationContext.getBeanNamesForType(AopConfig.class)).isEmpty();
        assertThat(applicationContext.getBeanNamesForType(SelfInvocationDemoComponents.class))
                .isEmpty();
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderSpringCore() throws Exception {
        mvc.perform(get("/api/v1/laboratories/self-invocation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("self-invocation"))
                .andExpect(jsonPath("$.title").value("Self-Invocation Trap Lab"))
                .andExpect(jsonPath("$.scenarios[0].title").value("A call through the proxy runs the advice"))
                .andExpect(jsonPath("$.scenarios[1].title").value("this.inner() skips the advice"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Calling yourself through the proxy fixes it"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("@Transactional on a self-invoked method opens no transaction"))
                .andExpect(jsonPath("$.visualizations.length()").value(4))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[2]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[3]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/self-invocation").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Kendini Çağırma Tuzağı Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Proxy üzerinden çağrı advice'i çalıştırır"))
                .andExpect(jsonPath("$.scenarios[1].title").value("this.inner() advice'i atlar"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Kendini proxy üzerinden çağırmak sorunu düzeltir"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("@Transactional ile kendini çağrılan metot transaction açmaz"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[2].id").value("spring"))
                .andExpect(jsonPath("$.groups[2].modules[0].id").value("spring-core"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[0]").value("bean-graph"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[1]").value("self-invocation"));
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
                        && (e.data().containsKey("calls") || e.data().containsKey("calculations")))
                .toList();
    }

    private static TraceEvent callsEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("calls"))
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
    private static List<Map<String, Object>> callRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calls");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
