package com.javadeeplab.springcore.aop.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult.Calculation;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult.CallStep;
import com.javadeeplab.springcore.aop.model.SelfInvocationExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class SelfInvocationServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(20)
    void externalCallRunsTheAdviceThroughTheProxyAndReportsTheProxyKind() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        SelfInvocationResult result = service.run(SelfInvocationExperiment.EXTERNAL_CALL);

        assertThat(result.experiment()).isEqualTo("external-call");
        assertThat(calculation(result, "bean is an AOP proxy"))
                .isEqualTo(new Calculation("bean is an AOP proxy", "Boolean", "true", "true", true));
        assertThat(calculation(result, "bean is a CGLIB proxy"))
                .isEqualTo(new Calculation("bean is a CGLIB proxy", "Boolean", "true", "true", true));
        assertThat(calculation(result, "advice runs on a call through the proxy"))
                .isEqualTo(new Calculation("advice runs on a call through the proxy", "Integer", "1", "1", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        assertThat(result.calls()).extracting(CallStep::seq).containsExactly(1, 2, 3, 4);
        assertThat(result.calls())
                .extracting(CallStep::from)
                .containsExactly("caller", "proxy", "advice", "target.inner");
        assertThat(result.calls())
                .extracting(CallStep::to)
                .containsExactly("proxy", "advice", "target.inner", "advice");
        assertThat(result.calls()).allSatisfy(call -> assertThat(call.note()).isNotBlank());
        assertThat(result.calls().get(1).note()).contains("@Audited").contains("inner()");
    }

    @Test
    @Timeout(20)
    void selfInvocationSkipsTheAdviceButStillExecutesInner() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        SelfInvocationResult result = service.run(SelfInvocationExperiment.SELF_INVOCATION);

        assertThat(result.experiment()).isEqualTo("self-invocation");
        assertThat(calculation(result, "advice runs for this.inner()"))
                .isEqualTo(new Calculation("advice runs for this.inner()", "Integer", "0", "0", true));
        assertThat(calculation(result, "inner() still executed"))
                .isEqualTo(new Calculation("inner() still executed", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        assertThat(result.calls()).extracting(CallStep::seq).containsExactly(1, 2, 3, 4, 5);
        assertThat(result.calls())
                .extracting(CallStep::from)
                .containsExactly("caller", "proxy", "target.outer", "target.inner", "target.outer");
        assertThat(result.calls())
                .extracting(CallStep::to)
                .containsExactly("proxy", "target.outer", "target.inner", "target.outer", "caller");
        assertThat(result.calls()).noneMatch(call -> "advice".equals(call.from()) || "advice".equals(call.to()));
    }

    @Test
    @Timeout(20)
    void selfInjectionFixCallsInnerThroughTheProxyAndRunsTheAdvice() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        SelfInvocationResult result = service.run(SelfInvocationExperiment.SELF_INJECTION_FIX);

        assertThat(result.experiment()).isEqualTo("self-injection-fix");
        assertThat(calculation(result, "advice runs when inner() is called through the self proxy"))
                .isEqualTo(new Calculation(
                        "advice runs when inner() is called through the self proxy", "Integer", "1", "1", true));
        assertThat(calculation(result, "inner() still executed"))
                .isEqualTo(new Calculation("inner() still executed", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        assertThat(result.calls())
                .extracting(CallStep::from)
                .containsExactly(
                        "caller", "proxy", "target.outer", "proxy", "advice", "target.inner", "advice", "target.outer");
        assertThat(result.calls())
                .extracting(CallStep::to)
                .containsExactly(
                        "proxy", "target.outer", "proxy", "advice", "target.inner", "advice", "target.outer", "caller");
        assertThat(result.calls().get(2).note()).contains("ObjectProvider");
    }

    @Test
    @Timeout(20)
    void transactionalSelfInvocationOpensNoTransactionUntilCalledThroughTheProxy() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        SelfInvocationResult result = service.run(SelfInvocationExperiment.TRANSACTIONAL_SELF_INVOCATION);

        assertThat(result.experiment()).isEqualTo("transactional-self-invocation");
        assertThat(calculation(result, "transactions begun by outerTx()"))
                .isEqualTo(new Calculation("transactions begun by outerTx()", "Integer", "0", "0", true));
        assertThat(calculation(result, "transaction active inside self-invoked innerTx()"))
                .isEqualTo(new Calculation(
                        "transaction active inside self-invoked innerTx()", "Boolean", "false", "false", true));
        assertThat(calculation(result, "transactions begun by outerTxViaProxy()"))
                .isEqualTo(new Calculation("transactions begun by outerTxViaProxy()", "Integer", "1", "1", true));
        assertThat(calculation(result, "transaction active inside proxied innerTx()"))
                .isEqualTo(new Calculation(
                        "transaction active inside proxied innerTx()", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(4);

        assertThat(result.calls())
                .extracting(CallStep::seq)
                .containsExactlyElementsOf(
                        java.util.stream.IntStream.rangeClosed(1, result.calls().size())
                                .boxed()
                                .toList());
        List<String> participants = new ArrayList<>();
        for (CallStep call : result.calls()) {
            participants.add(call.from());
            participants.add(call.to());
        }
        assertThat(participants).contains("caller", "proxy", "advice", "target.outer", "target.inner", "txManager");
        assertThat(result.calls())
                .filteredOn(call -> "txManager".equals(call.from()) || "txManager".equals(call.to()))
                .isNotEmpty();
        long doBeginSteps = result.calls().stream()
                .filter(call -> call.note().contains("doBegin()"))
                .count();
        assertThat(doBeginSteps).isEqualTo(1);
        int firstSelfTx = result.calls()
                .indexOf(result.calls().stream()
                        .filter(call -> call.note().contains("actualTransactionActive=false"))
                        .findFirst()
                        .orElseThrow());
        int doBeginStep = result.calls()
                .indexOf(result.calls().stream()
                        .filter(call -> call.note().contains("doBegin()"))
                        .findFirst()
                        .orElseThrow());
        assertThat(firstSelfTx).isLessThan(doBeginStep);
    }

    @Test
    @Timeout(20)
    void recordsTheCallStepsAndTheCheckedFactsAsObservedNotes() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        SelfInvocationResult result = service.run(SelfInvocationExperiment.EXTERNAL_CALL);

        List<TraceEvent> events = recorded(2);
        TraceEvent callsEvent = events.get(0);
        assertThat(callsEvent.eventType()).isEqualTo(EventType.NOTE);
        assertThat(callsEvent.layer()).isEqualTo(Layer.SERVICE);
        assertThat(callsEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(callsEvent.className()).isEqualTo(SelfInvocationServiceImpl.class.getName());
        assertThat(callsEvent.methodName()).isEqualTo("externalCall");
        assertThat(callsEvent.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(callsEvent.title()).isEqualTo("Call through the proxy: advice ran 1 time(s)");
        assertThat(callsEvent.explanation()).isNotBlank();
        assertThat(callsEvent.data()).containsOnlyKeys("calls");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calls =
                (List<Map<String, Object>>) callsEvent.data().get("calls");
        assertThat(calls).hasSize(result.calls().size());
        assertThat(calls).allSatisfy(call -> assertThat(call).containsOnlyKeys("seq", "from", "to", "note"));
        assertThat(calls.getFirst())
                .containsEntry("seq", 1)
                .containsEntry("from", "caller")
                .containsEntry("to", "proxy");

        TraceEvent checked = events.get(1);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.methodName()).isEqualTo("externalCall");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 AOP facts; 0 differ from the observed calls");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(3);
        assertThat(calculationRows(checked))
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
    }

    @Test
    @Timeout(20)
    void transactionalExperimentRecordsItsOwnTitlesAndCalls() {
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(recorder);

        service.run(SelfInvocationExperiment.TRANSACTIONAL_SELF_INVOCATION);

        List<TraceEvent> events = recorded(2);
        assertThat(events.get(0).methodName()).isEqualTo("transactionalSelfInvocation");
        assertThat(events.get(0).title())
                .isEqualTo("@Transactional self-invocation: 0 transaction(s) for outerTx(), 1 through the proxy");
        assertThat(events.get(0).data()).containsOnlyKeys("calls");
        assertThat(events.get(1).title()).isEqualTo("Checked 4 AOP facts; 0 differ from the observed calls");
        assertThat(events.get(1).data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(events.get(1))).hasSize(4);
    }

    @Test
    @Timeout(60)
    void concurrentRunsDoNotShareCountersOrSteps() throws Exception {
        TraceRecorder silent = mock(TraceRecorder.class, withSettings().stubOnly());
        SelfInvocationServiceImpl service = new SelfInvocationServiceImpl(silent);
        List<SelfInvocationExperiment> experiments = List.of(
                SelfInvocationExperiment.EXTERNAL_CALL,
                SelfInvocationExperiment.SELF_INVOCATION,
                SelfInvocationExperiment.SELF_INJECTION_FIX,
                SelfInvocationExperiment.TRANSACTIONAL_SELF_INVOCATION);
        int iterations = 3;
        int workers = experiments.size();
        CyclicBarrier start = new CyclicBarrier(workers);
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        try {
            List<Future<List<SelfInvocationResult>>> futures = new ArrayList<>();
            for (SelfInvocationExperiment experiment : experiments) {
                futures.add(executor.submit(() -> {
                    start.await();
                    List<SelfInvocationResult> results = new ArrayList<>();
                    for (int i = 0; i < iterations; i++) {
                        results.add(service.run(experiment));
                    }
                    return results;
                }));
            }
            for (int worker = 0; worker < workers; worker++) {
                SelfInvocationExperiment experiment = experiments.get(worker);
                for (SelfInvocationResult result : futures.get(worker).get()) {
                    assertThat(result.experiment()).isEqualTo(experiment.slug());
                    assertThat(result.calculations())
                            .extracting(Calculation::exact)
                            .containsOnly(true);
                    assertThat(result.calls())
                            .extracting(CallStep::seq)
                            .containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(
                                            1, result.calls().size())
                                    .boxed()
                                    .toList());
                    switch (experiment) {
                        case EXTERNAL_CALL, SELF_INJECTION_FIX ->
                            assertThat(result.calls()).anyMatch(call -> "advice".equals(call.from()));
                        case SELF_INVOCATION ->
                            assertThat(result.calls())
                                    .noneMatch(call -> "advice".equals(call.from()) || "advice".equals(call.to()));
                        case TRANSACTIONAL_SELF_INVOCATION ->
                            assertThat(result.calls())
                                    .filteredOn(call -> "txManager".equals(call.from()))
                                    .hasSize(2);
                    }
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> SelfInvocationExperiment.fromSlug("private-method"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Self-invocation experiment");
    }

    private static Calculation calculation(SelfInvocationResult result, String expression) {
        return result.calculations().stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No calculation: " + expression));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
