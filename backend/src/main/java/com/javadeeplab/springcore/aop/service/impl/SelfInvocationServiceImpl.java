package com.javadeeplab.springcore.aop.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.stereotype.Service;

import com.javadeeplab.springcore.aop.dto.SelfInvocationResult;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult.Calculation;
import com.javadeeplab.springcore.aop.dto.SelfInvocationResult.CallStep;
import com.javadeeplab.springcore.aop.model.SelfInvocationExperiment;
import com.javadeeplab.springcore.aop.service.SelfInvocationService;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.GreetingService;
import com.javadeeplab.springcore.aop.service.impl.SelfInvocationDemoComponents.Recorder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one self-invocation experiment in a fresh child context and records two {@code OBSERVED} notes: one with the
 * observed call steps in {@code data.calls}, and a final one with the checked facts in {@code data.calculations}.
 */
@Service
public class SelfInvocationServiceImpl implements SelfInvocationService {

    private static final String CLASS_NAME = SelfInvocationServiceImpl.class.getName();

    private final TraceRecorder recorder;

    public SelfInvocationServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public SelfInvocationResult run(SelfInvocationExperiment experiment) {
        String slug = experiment.slug();
        Observed observed = switch (experiment) {
            case EXTERNAL_CALL -> externalCall();
            case SELF_INVOCATION -> selfInvocation();
            case SELF_INJECTION_FIX -> selfInjectionFix();
            case TRANSACTIONAL_SELF_INVOCATION -> transactionalSelfInvocation();
        };
        List<CallStep> calls = observed.calls();
        List<Calculation> calculations = observed.calculations();
        String methodName = methodName(experiment);

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "aop01." + slug + ".title",
                                observed.titleArguments().toArray()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("aop01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of(
                        "calls",
                        calls.stream().map(SelfInvocationServiceImpl::asMap).toList())));

        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("aop01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("aop01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(SelfInvocationServiceImpl::asMap)
                                .toList())));
        return new SelfInvocationResult(slug, calls, calculations);
    }

    /** Experiment 1: a call through the proxy runs the advice. */
    private Observed externalCall() {
        try (AnnotationConfigApplicationContext context = openContext()) {
            GreetingService bean = context.getBean(GreetingService.class);
            Recorder run = context.getBean(Recorder.class);
            boolean aopProxy = AopUtils.isAopProxy(bean);
            boolean cglibProxy = AopUtils.isCglibProxy(bean);

            run.step("caller", "proxy", "call inner() on the Spring proxy bean");
            bean.inner();

            int adviceCount = run.adviceCount();
            List<CallStep> calls = run.steps();
            List<Calculation> calculations = List.of(
                    bool("bean is an AOP proxy", aopProxy, true),
                    bool("bean is a CGLIB proxy", cglibProxy, true),
                    integer("advice runs on a call through the proxy", adviceCount, 1));
            return new Observed(calls, calculations, List.of(adviceCount));
        }
    }

    /** Experiment 2: this.inner() skips the proxy and the advice. */
    private Observed selfInvocation() {
        try (AnnotationConfigApplicationContext context = openContext()) {
            GreetingService bean = context.getBean(GreetingService.class);
            Recorder run = context.getBean(Recorder.class);

            run.step("caller", "proxy", "call outer() on the Spring proxy bean");
            bean.outer();

            int adviceCount = run.adviceCount();
            int innerExecutions = run.innerExecutions();
            List<CallStep> calls = run.steps();
            List<Calculation> calculations = List.of(
                    integer("advice runs for this.inner()", adviceCount, 0),
                    bool("inner() still executed", innerExecutions == 1, true));
            return new Observed(calls, calculations, List.of(adviceCount, innerExecutions));
        }
    }

    /** Experiment 3: calling inner() through the self proxy runs the advice again. */
    private Observed selfInjectionFix() {
        try (AnnotationConfigApplicationContext context = openContext()) {
            GreetingService bean = context.getBean(GreetingService.class);
            Recorder run = context.getBean(Recorder.class);

            run.step("caller", "proxy", "call outerViaProxy() on the Spring proxy bean");
            bean.outerViaProxy();

            int adviceCount = run.adviceCount();
            int innerExecutions = run.innerExecutions();
            List<CallStep> calls = run.steps();
            List<Calculation> calculations = List.of(
                    integer("advice runs when inner() is called through the self proxy", adviceCount, 1),
                    bool("inner() still executed", innerExecutions == 1, true));
            return new Observed(calls, calculations, List.of(adviceCount));
        }
    }

    /** Experiment 4: @Transactional on a self-invoked method opens no transaction until it goes through the proxy. */
    private Observed transactionalSelfInvocation() {
        try (AnnotationConfigApplicationContext context = openContext()) {
            GreetingService bean = context.getBean(GreetingService.class);
            Recorder run = context.getBean(Recorder.class);

            int beforeSelf = run.transactionsBegun();
            run.step("caller", "proxy", "call outerTx() on the Spring proxy bean");
            bean.outerTx();
            int begunBySelf = run.transactionsBegun() - beforeSelf;

            int beforeProxy = run.transactionsBegun();
            run.step("caller", "proxy", "call outerTxViaProxy() on the Spring proxy bean");
            bean.outerTxViaProxy();
            int begunByProxy = run.transactionsBegun() - beforeProxy;

            List<Boolean> activeObservations = run.activeTransactionObservations();
            boolean activeInsideSelf = activeObservations.get(0);
            boolean activeInsideProxy = activeObservations.get(1);
            List<CallStep> calls = run.steps();
            List<Calculation> calculations = List.of(
                    integer("transactions begun by outerTx()", begunBySelf, 0),
                    bool("transaction active inside self-invoked innerTx()", activeInsideSelf, false),
                    integer("transactions begun by outerTxViaProxy()", begunByProxy, 1),
                    bool("transaction active inside proxied innerTx()", activeInsideProxy, true));
            return new Observed(calls, calculations, List.of(begunBySelf, begunByProxy));
        }
    }

    /** Opens a fresh child context with the lab's config and demo beans; closing it discards all per-run state. */
    private static AnnotationConfigApplicationContext openContext() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(SelfInvocationDemoComponents.AopConfig.class);
        context.refresh();
        return context;
    }

    private static String methodName(SelfInvocationExperiment experiment) {
        return switch (experiment) {
            case EXTERNAL_CALL -> "externalCall";
            case SELF_INVOCATION -> "selfInvocation";
            case SELF_INJECTION_FIX -> "selfInjectionFix";
            case TRANSACTIONAL_SELF_INVOCATION -> "transactionalSelfInvocation";
        };
    }

    private static Calculation integer(String expression, int value, int expected) {
        return new Calculation(
                expression, "Integer", String.valueOf(value), String.valueOf(expected), value == expected);
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static Map<String, Object> asMap(CallStep step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("seq", step.seq());
        map.put("from", step.from());
        map.put("to", step.to());
        map.put("note", step.note());
        return map;
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    private record Observed(List<CallStep> calls, List<Calculation> calculations, List<Object> titleArguments) {}
}
