package com.javadeeplab.springcore.mapping.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.AopUtils;

import com.javadeeplab.ecommerce.product.mapper.ProductMapper;
import com.javadeeplab.ecommerce.product.mapper.ProductMapperImpl;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.springcore.mapping.dto.MapStructLabResult;
import com.javadeeplab.springcore.mapping.dto.MapStructLabResult.Calculation;
import com.javadeeplab.springcore.mapping.model.MapStructLabExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class MapStructLabServiceImplTest {

    private static final String GENERATED_CLASS = "com.javadeeplab.ecommerce.product.mapper.ProductMapperImpl";

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final MapStructLabServiceImpl service = new MapStructLabServiceImpl(new ProductMapperImpl(), recorder);

    @Test
    @Timeout(20)
    void generatedImplementationObservesThePlainGeneratedClass() {
        MapStructLabResult result = service.run(MapStructLabExperiment.GENERATED_IMPLEMENTATION);

        assertThat(result.experiment()).isEqualTo("generated-implementation");
        assertThat(calculation(result, "generated target class simple name"))
                .isEqualTo(new Calculation(
                        "generated target class simple name",
                        "String",
                        "ProductMapperImpl",
                        "ProductMapperImpl",
                        true));
        assertThat(calculation(result, "AopUtils.isAopProxy(generated target)"))
                .isEqualTo(new Calculation("AopUtils.isAopProxy(generated target)", "Boolean", "false", "false", true));
        assertThat(calculation(result, "bean class implements ProductMapper"))
                .isEqualTo(new Calculation("bean class implements ProductMapper", "Boolean", "true", "true", true));
        assertThat(calculation(result, "generated source has no java.lang.reflect"))
                .isEqualTo(
                        new Calculation("generated source has no java.lang.reflect", "Boolean", "true", "true", true));
        assertThat(calculation(result, "generated source has a null check"))
                .isEqualTo(new Calculation("generated source has a null check", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(5);
    }

    @Test
    @Timeout(20)
    void updateVsPatchReportsNullAfterUpdateAndOriginalAfterPatch() {
        MapStructLabResult result = service.run(MapStructLabExperiment.UPDATE_VS_PATCH);

        assertThat(result.experiment()).isEqualTo("update-vs-patch");
        assertThat(calculation(result, "description after updateEntity"))
                .isEqualTo(new Calculation("description after updateEntity", "String", "null", "null", true));
        assertThat(calculation(result, "description after patchEntity"))
                .isEqualTo(new Calculation("description after patchEntity", "String", "original", "original", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(2);
    }

    @Test
    @Timeout(20)
    void ignoredTargetsKeepSkuAndDefaultStatusToDraft() {
        MapStructLabResult result = service.run(MapStructLabExperiment.IGNORED_TARGETS);

        assertThat(result.experiment()).isEqualTo("ignored-targets");
        assertThat(calculation(result, "sku after updateEntity"))
                .isEqualTo(new Calculation("sku after updateEntity", "String", "SKU-1", "SKU-1", true));
        assertThat(calculation(result, "status after toEntity with null request status"))
                .isEqualTo(new Calculation(
                        "status after toEntity with null request status", "String", "DRAFT", "DRAFT", true));
        assertThat(calculation(result, "category after toEntity"))
                .isEqualTo(new Calculation("category after toEntity", "String", "null", "null", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(3);
    }

    @Test
    @Timeout(20)
    void recordsTheMappingStepOnTheGeneratedClassAndTheCheckedFactsAsObservedNotes() {
        MapStructLabResult result = service.run(MapStructLabExperiment.UPDATE_VS_PATCH);

        List<TraceEvent> events = recorded(2);
        TraceEvent mapping = events.get(0);
        assertThat(mapping.eventType()).isEqualTo(EventType.NOTE);
        assertThat(mapping.layer()).isEqualTo(Layer.SERVICE);
        assertThat(mapping.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(mapping.className()).isEqualTo(GENERATED_CLASS);
        assertThat(mapping.methodName()).isEqualTo("patchEntity");
        assertThat(mapping.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(mapping.title())
                .isEqualTo("updateEntity: description after mapping is null; patchEntity: description is original");
        assertThat(mapping.explanation()).isNotBlank();
        assertThat(mapping.data()).containsOnlyKeys("mapping");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps =
                (List<Map<String, Object>>) mapping.data().get("mapping");
        assertThat(steps).hasSize(2);
        assertThat(steps).allSatisfy(step -> assertThat(step).containsOnlyKeys("step", "method", "input", "output"));
        assertThat(steps).extracting(step -> step.get("method")).containsExactly("updateEntity", "patchEntity");
        assertThat(steps.get(1)).containsEntry("output", "description=original");

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(MapStructLabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("updateVsPatch");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 2 mapping facts; 0 differ from the observed mappings");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(result.calculations().size());
        assertThat(calculationRows(checked))
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
    }

    @Test
    @Timeout(20)
    void eachExperimentNamesTheGeneratedMapperMethodThatRan() {
        service.run(MapStructLabExperiment.GENERATED_IMPLEMENTATION);
        List<TraceEvent> generated = recorded(2);
        assertThat(generated.get(0).className()).isEqualTo(GENERATED_CLASS);
        assertThat(generated.get(0).methodName()).isEqualTo("toResponse");
        assertThat(generated.get(0).title()).isEqualTo("The mapper bean is a generated class: ProductMapperImpl");
        assertThat(generated.get(1).methodName()).isEqualTo("generatedImplementation");
        assertThat(generated.get(1).title()).isEqualTo("Checked 5 mapping facts; 0 differ from the observed mappings");
        assertThat(calculationRows(generated.get(1))).hasSize(5);

        TraceRecorder otherRecorder = mock(TraceRecorder.class);
        MapStructLabServiceImpl otherService = new MapStructLabServiceImpl(new ProductMapperImpl(), otherRecorder);
        otherService.run(MapStructLabExperiment.IGNORED_TARGETS);
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(otherRecorder, times(2)).record(captor.capture());
        List<TraceEvent> ignored = captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
        assertThat(ignored.get(0).className()).isEqualTo(GENERATED_CLASS);
        assertThat(ignored.get(0).methodName()).isEqualTo("updateEntity");
        assertThat(ignored.get(0).title())
                .isEqualTo("Ignored targets keep their value: sku is SKU-1, status defaults to DRAFT");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps =
                (List<Map<String, Object>>) ignored.get(0).data().get("mapping");
        assertThat(steps).extracting(step -> step.get("method")).containsExactly("updateEntity", "toEntity");
        assertThat(ignored.get(1).methodName()).isEqualTo("ignoredTargets");
        assertThat(ignored.get(1).title()).isEqualTo("Checked 3 mapping facts; 0 differ from the observed mappings");
        assertThat(calculationRows(ignored.get(1))).hasSize(3);
    }

    @Test
    @Timeout(20)
    void unwrapsATracingProxyToTheGeneratedImplementation() {
        ProxyFactory factory = new ProxyFactory(new ProductMapperImpl());
        factory.setProxyTargetClass(true);
        ProductMapper proxy = (ProductMapper) factory.getProxy();
        assertThat(AopUtils.isAopProxy(proxy)).isTrue();

        TraceRecorder silent = mock(TraceRecorder.class, withSettings().stubOnly());
        MapStructLabResult result =
                new MapStructLabServiceImpl(proxy, silent).run(MapStructLabExperiment.GENERATED_IMPLEMENTATION);

        assertThat(calculation(result, "generated target class simple name").value())
                .isEqualTo("ProductMapperImpl");
        assertThat(calculation(result, "AopUtils.isAopProxy(generated target)").value())
                .isEqualTo("false");
        assertThat(calculation(result, "bean class implements ProductMapper").value())
                .isEqualTo("true");
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> MapStructLabExperiment.fromSlug("reflection-mapper"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("MapStruct experiment");
    }

    private static Calculation calculation(MapStructLabResult result, String expression) {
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
