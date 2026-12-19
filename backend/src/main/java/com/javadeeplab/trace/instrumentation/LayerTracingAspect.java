package com.javadeeplab.trace.instrumentation;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.framework.Advised;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.validation.annotation.Validated;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.validation.Valid;

/**
 * Spring AOP advice around controller, mapper, service and repository beans.
 * <p>
 * Order: LOWEST_PRECEDENCE - 100. That places this advice INSIDE method security ({@code @PreAuthorize}, order 200)
 * and OUTSIDE the transaction interceptor (LOWEST_PRECEDENCE). Consequences visible in traces:
 * <ul>
 *   <li>a method denied by {@code @PreAuthorize} never shows METHOD_ENTER;</li>
 *   <li>a service METHOD_ENTER appears before TX_BEGIN and its METHOD_EXIT after TX_COMMIT.</li>
 * </ul>
 * Being proxy-based, it cannot see private methods or self-invocation — by design (ADR-004).
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class LayerTracingAspect {

    private final TraceRecorder recorder;

    public LayerTracingAspect(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Around("within(com.javadeeplab..controller..*) && @within(org.springframework.web.bind.annotation.RestController)")
    public Object traceController(ProceedingJoinPoint pjp) throws Throwable {
        if (!recorder.isActive()) {
            return pjp.proceed();
        }
        recordValidationInference(pjp);
        return trace(
                pjp,
                Layer.CONTROLLER,
                pjp.getTarget().getClass().getName(),
                "Controller method'u çalışıyor. Argümanlar argument resolver'lar tarafından çözüldü.");
    }

    @Around("within(com.javadeeplab..mapper..*)")
    public Object traceMapper(ProceedingJoinPoint pjp) throws Throwable {
        if (!recorder.isActive()) {
            return pjp.proceed();
        }
        return trace(
                pjp,
                Layer.MAPPER,
                pjp.getTarget().getClass().getName(),
                "MapStruct'ın derleme zamanında ürettiği mapper implementasyonu çağrıldı (reflection yok).");
    }

    @Around("within(com.javadeeplab..service.impl..*)")
    public Object traceService(ProceedingJoinPoint pjp) throws Throwable {
        if (!recorder.isActive()) {
            return pjp.proceed();
        }
        return trace(
                pjp,
                Layer.SERVICE,
                pjp.getTarget().getClass().getName(),
                "Service proxy'si üzerinden ServiceImpl method'una girildi. @Transactional interceptor bu advice'ın içinde çalışır.");
    }

    @Around("execution(* org.springframework.data.repository.Repository+.*(..))")
    public Object traceRepository(ProceedingJoinPoint pjp) throws Throwable {
        Optional<Class<?>> repositoryInterface = applicationRepositoryInterface(pjp.getThis());
        if (!recorder.isActive() || repositoryInterface.isEmpty()) {
            return pjp.proceed();
        }
        return trace(
                pjp,
                Layer.REPOSITORY,
                repositoryInterface.get().getName(),
                "Spring Data repository proxy'si çağrıldı; asıl iş SimpleJpaRepository ve EntityManager'a devredilir.");
    }

    private Object trace(ProceedingJoinPoint pjp, Layer layer, String className, String explanation) throws Throwable {
        TraceContext context = TraceContextHolder.current().orElseThrow();
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        Method method = signature.getMethod();
        String simpleClass = className.substring(className.lastIndexOf('.') + 1);
        String spanId = context.newSpanId();
        Map<String, Object> enterData = enterData(pjp, layer, method);

        recorder.record(TraceRecorder.event(EventType.METHOD_ENTER, layer, simpleClass + "." + method.getName() + "()")
                .spanId(spanId)
                .status(TraceStatus.STARTED)
                .className(className)
                .methodName(method.getName())
                .annotation(annotationsOf(pjp, method))
                .inputSummary(recorder.sanitizer().summarize(argumentsOf(signature, pjp.getArgs())))
                .data(enterData)
                .explanation(explanation));
        context.pushSpan(spanId);
        long start = System.nanoTime();
        try {
            Object result = pjp.proceed();
            context.popSpan(spanId);
            recorder.record(TraceRecorder.event(
                            EventType.METHOD_EXIT, layer, simpleClass + "." + method.getName() + "() returned")
                    .parentSpanId(spanId)
                    .status(TraceStatus.SUCCESS)
                    .durationMicros((System.nanoTime() - start) / 1_000)
                    .className(className)
                    .methodName(method.getName())
                    .outputSummary(recorder.sanitizer().summarize(result))
                    .explanation(simpleClass + "." + method.getName() + "() başarıyla döndü."));
            return result;
        } catch (Throwable ex) {
            context.popSpan(spanId);
            recorder.record(TraceRecorder.event(
                            EventType.EXCEPTION,
                            layer,
                            simpleClass + "." + method.getName() + "() threw "
                                    + ex.getClass().getSimpleName())
                    .parentSpanId(spanId)
                    .status(TraceStatus.FAILED)
                    .durationMicros((System.nanoTime() - start) / 1_000)
                    .className(className)
                    .methodName(method.getName())
                    .outputSummary(ex.getClass().getName() + ": " + ex.getMessage())
                    .explanation("Exception bu katmandan yukarı doğru propagate ediliyor.")
                    .educationalNote(
                            layer == Layer.SERVICE
                                    ? "RuntimeException @Transactional sınırını geçerse transaction varsayılan olarak ROLLBACK olur."
                                    : null));
            throw ex;
        }
    }

    private Map<String, Object> enterData(ProceedingJoinPoint pjp, Layer layer, Method method) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("proxyType", AopUtils.isJdkDynamicProxy(pjp.getThis()) ? "JDK dynamic proxy" : "CGLIB proxy");
        if (layer == Layer.SERVICE || layer == Layer.REPOSITORY) {
            data.put("transactionActive", TransactionSynchronizationManager.isActualTransactionActive());
            data.put("transactionName", TransactionSynchronizationManager.getCurrentTransactionName());
            data.put("transactionReadOnly", TransactionSynchronizationManager.isCurrentTransactionReadOnly());
        }
        data.put("method", method.toGenericString());
        return data;
    }

    private void recordValidationInference(ProceedingJoinPoint pjp) {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Annotation[][] parameterAnnotations = method.getParameterAnnotations();
        String validated = java.util.stream.IntStream.range(0, parameterAnnotations.length)
                .filter(i -> Arrays.stream(parameterAnnotations[i])
                        .anyMatch(a -> a instanceof Valid || a instanceof Validated))
                .mapToObj(i -> method.getParameterTypes()[i].getSimpleName())
                .collect(Collectors.joining(", "));
        if (validated.isEmpty()) {
            return;
        }
        recorder.record(
                TraceRecorder.event(EventType.VALIDATION, Layer.VALIDATION, "Bean Validation passed: " + validated)
                        .observationType(ObservationType.INFERRED)
                        .status(TraceStatus.SUCCESS)
                        .className(pjp.getTarget().getClass().getName())
                        .methodName(method.getName())
                        .annotation("@Valid")
                        .explanation("@Valid parametre(ler)i doğrulandı. Doğrulama başarısız olsaydı "
                                + "MethodArgumentNotValidException fırlatılır ve controller method'una hiç girilmezdi.")
                        .educationalNote("INFERRED: Validator'ı doğrudan hook'lamıyoruz; controller'a girildiği için "
                                + "doğrulamanın geçtiği kesindir. Başarısız doğrulama ise OBSERVED olarak gelir."));
    }

    private static Map<String, Object> argumentsOf(MethodSignature signature, Object[] args) {
        Map<String, Object> result = new LinkedHashMap<>();
        String[] names = signature.getParameterNames();
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            String name = names != null && i < names.length ? names[i] : "arg" + i;
            result.put(
                    name,
                    isSummarizable(arg)
                            ? arg
                            : arg == null ? null : arg.getClass().getSimpleName());
        }
        return result;
    }

    private static boolean isSummarizable(Object arg) {
        if (arg == null) {
            return true;
        }
        String type = arg.getClass().getName();
        // Servlet / security objects are not data; summarize them by type only.
        return !(type.startsWith("jakarta.servlet")
                || type.startsWith("org.springframework.security")
                || type.startsWith("org.apache"));
    }

    private static String annotationsOf(ProceedingJoinPoint pjp, Method method) {
        Class<?> targetClass = AopUtils.getTargetClass(pjp.getTarget());
        Method specific = AopUtils.getMostSpecificMethod(method, targetClass);
        StringBuilder sb = new StringBuilder();
        Transactional tx = Optional.ofNullable(
                        AnnotatedElementUtils.findMergedAnnotation(specific, Transactional.class))
                .orElse(AnnotatedElementUtils.findMergedAnnotation(targetClass, Transactional.class));
        if (tx != null) {
            sb.append("@Transactional(readOnly=")
                    .append(tx.readOnly())
                    .append(", propagation=")
                    .append(tx.propagation())
                    .append(") ");
        }
        PreAuthorize pre = AnnotatedElementUtils.findMergedAnnotation(specific, PreAuthorize.class);
        if (pre != null) {
            sb.append("@PreAuthorize(\"").append(pre.value()).append("\")");
        }
        String result = sb.toString().trim();
        return result.isEmpty() ? null : result;
    }

    private static Optional<Class<?>> applicationRepositoryInterface(Object proxy) {
        if (!(proxy instanceof Advised advised)) {
            return Optional.empty();
        }
        return Arrays.stream(advised.getProxiedInterfaces())
                .filter(i -> i.getName().startsWith("com.javadeeplab."))
                .findFirst();
    }
}
