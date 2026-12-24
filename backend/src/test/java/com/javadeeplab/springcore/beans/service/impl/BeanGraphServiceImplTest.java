package com.javadeeplab.springcore.beans.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.identity.FakeIdentityBean;
import com.javadeeplab.sample.security.FakeSecurityBean;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanEdge;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanGraph;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanNode;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.Calculation;
import com.javadeeplab.springcore.beans.model.BeanGraphExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class BeanGraphServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(10)
    void applicationGraphReadsTheLiveContextAndExcludesIdentityAndSecurityBeans() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(RaceController.class, RaceService.class, FakeIdentityBean.class, FakeSecurityBean.class);
            // A lambda bean in a lab package whose name alone says "security" (like securityAuditorAware).
            Supplier<String> auditor = () -> "auditor";
            context.registerBean("securityAuditorAware", Supplier.class, () -> auditor);
            context.refresh();
            BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, context.getBeanFactory());

            BeanGraphResult result = service.run(BeanGraphExperiment.APPLICATION_GRAPH);

            assertThat(result.experiment()).isEqualTo("application-graph");
            BeanGraph graph = result.beanGraph();
            assertThat(graph.truncated()).isFalse();
            assertThat(graph.nodeCount()).isEqualTo(graph.nodes().size()).isEqualTo(2);
            assertThat(graph.edgeCount()).isEqualTo(graph.edges().size()).isEqualTo(1);

            BeanNode controller = nodeByLabel(graph, "RaceController");
            BeanNode serviceNode = nodeByLabel(graph, "RaceService");
            assertThat(controller.type()).isEqualTo("CONTROLLER");
            assertThat(controller.module()).isEqualTo("springcore.beans");
            assertThat(controller.scope()).isEqualTo("singleton");
            assertThat(serviceNode.type()).isEqualTo("SERVICE");
            assertThat(serviceNode.module()).isEqualTo("springcore.beans");
            assertThat(serviceNode.scope()).isEqualTo("singleton");
            assertThat(graph.edges()).containsExactly(new BeanEdge(controller.id(), serviceNode.id()));
            assertThat(graph.nodes())
                    .extracting(BeanNode::id)
                    .doesNotContain("fakeIdentityBean", "fakeSecurityBean", "securityAuditorAware");
            assertThat(graph.nodes())
                    .noneMatch(node -> node.label().toLowerCase().contains("identity")
                            || node.label().toLowerCase().contains("security"));
            // Sorted by module then id.
            List<BeanNode> sorted = graph.nodes().stream()
                    .sorted((a, b) -> {
                        int module = a.module().compareTo(b.module());
                        return module != 0 ? module : a.id().compareTo(b.id());
                    })
                    .toList();
            assertThat(graph.nodes()).containsExactlyElementsOf(sorted);

            assertThat(calculation(result, "beans in the laboratory graph"))
                    .isEqualTo(new Calculation("beans in the laboratory graph", "Integer", "2", "> 0", true));
            assertThat(calculation(result, "edges between them"))
                    .isEqualTo(new Calculation("edges between them", "Integer", "1", "> 0", true));
            assertThat(calculation(result, "RaceController depends on RaceService"))
                    .isEqualTo(
                            new Calculation("RaceController depends on RaceService", "Boolean", "true", "true", true));
            assertThat(calculation(result, "every included bean is a singleton"))
                    .isEqualTo(new Calculation("every included bean is a singleton", "Boolean", "true", "true", true));
            assertThat(calculation(result, "identity or security nodes in the graph"))
                    .isEqualTo(new Calculation("identity or security nodes in the graph", "Integer", "0", "0", true));
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        }
    }

    @Test
    void generatedClassesAreLabelledByBeanName() {
        Runnable lambda = () -> {};
        Object anonymous = new Object() {};
        assertThat(BeanGraphServiceImpl.labelOf("myLambda", lambda.getClass())).isEqualTo("myLambda");
        assertThat(BeanGraphServiceImpl.labelOf("myAnonymous", anonymous.getClass()))
                .isEqualTo("myAnonymous");
        assertThat(BeanGraphServiceImpl.labelOf("raceController", RaceController.class))
                .isEqualTo("RaceController");
    }

    @Test
    @Timeout(10)
    void applicationGraphRecordsTheGraphAndTheCheckedFacts() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(RaceController.class, RaceService.class);
            context.refresh();
            BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, context.getBeanFactory());

            BeanGraphResult result = service.run(BeanGraphExperiment.APPLICATION_GRAPH);

            List<TraceEvent> events = recorded(2);
            TraceEvent graphEvent = events.get(0);
            assertThat(graphEvent.eventType()).isEqualTo(EventType.NOTE);
            assertThat(graphEvent.layer()).isEqualTo(Layer.SERVICE);
            assertThat(graphEvent.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(graphEvent.className()).isEqualTo(BeanGraphServiceImpl.class.getName());
            assertThat(graphEvent.methodName()).isEqualTo("applicationGraph");
            assertThat(graphEvent.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(graphEvent.title()).isEqualTo("Application context graph: 2 beans and 1 dependency edges");
            assertThat(graphEvent.explanation()).isNotBlank();
            assertThat(graphEvent.data()).containsOnlyKeys("beanGraph");
            @SuppressWarnings("unchecked")
            Map<String, Object> graph = (Map<String, Object>) graphEvent.data().get("beanGraph");
            assertThat(graph).containsOnlyKeys("nodes", "edges", "nodeCount", "edgeCount", "truncated");
            assertThat(graph)
                    .containsEntry("nodeCount", 2)
                    .containsEntry("edgeCount", 1)
                    .containsEntry("truncated", false);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> nodes = (List<Map<String, Object>>) graph.get("nodes");
            assertThat(nodes)
                    .allSatisfy(node -> assertThat(node).containsOnlyKeys("id", "label", "type", "module", "scope"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> edges = (List<Map<String, Object>>) graph.get("edges");
            assertThat(edges).singleElement().satisfies(edge -> assertThat(edge).containsOnlyKeys("from", "to"));

            TraceEvent checked = events.get(1);
            assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(checked.methodName()).isEqualTo("applicationGraph");
            assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(checked.title()).isEqualTo("Checked 5 bean graph facts; 0 differ from the observed context");
            assertThat(checked.data()).containsOnlyKeys("calculations");
            assertThat(calculationRows(checked)).hasSize(5);
            assertThat(calculationRows(checked))
                    .allSatisfy(row ->
                            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
            assertThat(result.beanGraph().nodeCount()).isEqualTo(2);
        }
    }

    @Test
    @Timeout(10)
    void beanScopesObservesSingletonPrototypeFrozenInjectionAndObjectProvider() {
        BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, null);

        BeanGraphResult result = service.run(BeanGraphExperiment.BEAN_SCOPES);

        assertThat(result.experiment()).isEqualTo("bean-scopes");
        assertThat(calculation(result, "singleton getBean twice returns the same instance"))
                .isEqualTo(new Calculation(
                        "singleton getBean twice returns the same instance", "Boolean", "true", "true", true));
        assertThat(calculation(result, "prototype getBean twice returns the same instance"))
                .isEqualTo(new Calculation(
                        "prototype getBean twice returns the same instance", "Boolean", "false", "false", true));
        assertThat(calculation(result, "injected prototype seen twice through the holder is the same instance"))
                .isEqualTo(new Calculation(
                        "injected prototype seen twice through the holder is the same instance",
                        "Boolean",
                        "true",
                        "true",
                        true));
        assertThat(calculation(result, "ObjectProvider.getObject() twice returns the same instance"))
                .isEqualTo(new Calculation(
                        "ObjectProvider.getObject() twice returns the same instance",
                        "Boolean",
                        "false",
                        "false",
                        true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        BeanGraph graph = result.beanGraph();
        assertThat(graph.truncated()).isFalse();
        assertThat(graph.nodeCount()).isEqualTo(4);
        assertThat(graph.nodes())
                .extracting(BeanNode::label)
                .containsExactlyInAnyOrder(
                        "SingletonComponent", "PrototypeComponent", "PrototypeHolder", "ProviderHolder");
        assertThat(graph.nodes()).allSatisfy(node -> {
            assertThat(node.type()).isEqualTo("COMPONENT");
            assertThat(node.module()).isEqualTo("springcore.beans");
        });
        assertThat(nodeByLabel(graph, "SingletonComponent").scope()).isEqualTo("singleton");
        assertThat(nodeByLabel(graph, "PrototypeComponent").scope()).isEqualTo("prototype");
        assertThat(nodeByLabel(graph, "PrototypeHolder").scope()).isEqualTo("singleton");
        assertThat(nodeByLabel(graph, "ProviderHolder").scope()).isEqualTo("singleton");
        BeanNode holder = nodeByLabel(graph, "PrototypeHolder");
        BeanNode prototype = nodeByLabel(graph, "PrototypeComponent");
        assertThat(graph.edges()).contains(new BeanEdge(holder.id(), prototype.id()));
        assertThat(graph.edges()).noneMatch(edge -> edge.from().equals(edge.to()));
    }

    @Test
    @Timeout(10)
    void beanScopesRecordsTheChildGraphAndCalculationsAsObservedNotes() {
        BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, null);

        service.run(BeanGraphExperiment.BEAN_SCOPES);

        List<TraceEvent> events = recorded(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(BeanGraphServiceImpl.class.getName());
            assertThat(event.methodName()).isEqualTo("beanScopes");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(event.title()).isNotBlank();
            assertThat(event.explanation()).isNotBlank();
        });
        assertThat(events.get(0).title()).isEqualTo("Bean scopes: singleton, prototype and the frozen prototype");
        assertThat(events.get(0).data()).containsOnlyKeys("beanGraph");
        @SuppressWarnings("unchecked")
        Map<String, Object> graph = (Map<String, Object>) events.get(0).data().get("beanGraph");
        assertThat(graph).containsEntry("nodeCount", 4);
        assertThat(events.get(1).title()).isEqualTo("Checked 4 bean graph facts; 0 differ from the observed context");
        assertThat(events.get(1).data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(events.get(1))).hasSize(4);
    }

    @Test
    @Timeout(15)
    void circularDependencyCatchesConstructorCycleAndLazyBreaksIt() {
        BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, null);

        BeanGraphResult result = service.run(BeanGraphExperiment.CIRCULAR_DEPENDENCY);

        assertThat(result.experiment()).isEqualTo("circular-dependency");
        assertThat(calculation(result, "constructor cycle fails"))
                .isEqualTo(new Calculation(
                        "constructor cycle fails",
                        "String",
                        "BeanCurrentlyInCreationException",
                        "BeanCurrentlyInCreationException",
                        true));
        assertThat(calculation(result, "@Lazy on one side lets the constructor cycle start"))
                .isEqualTo(new Calculation(
                        "@Lazy on one side lets the constructor cycle start", "Boolean", "true", "true", true));
        assertThat(calculation(result, "both @Lazy cycle beans are registered"))
                .isEqualTo(new Calculation("both @Lazy cycle beans are registered", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        BeanGraph graph = result.beanGraph();
        assertThat(graph.truncated()).isFalse();
        assertThat(graph.nodeCount()).isEqualTo(2);
        assertThat(graph.nodes()).extracting(BeanNode::label).containsExactlyInAnyOrder("LazyCycleA", "LazyCycleB");
        BeanNode a = nodeByLabel(graph, "LazyCycleA");
        BeanNode b = nodeByLabel(graph, "LazyCycleB");
        assertThat(graph.edges()).containsExactlyInAnyOrder(new BeanEdge(a.id(), b.id()), new BeanEdge(b.id(), a.id()));
        assertThat(graph.edgeCount()).isEqualTo(2);
    }

    @Test
    @Timeout(15)
    void circularDependencyRecordsTheGraphAndTheCycleFactsAsObservedNotes() {
        BeanGraphServiceImpl service = new BeanGraphServiceImpl(recorder, null);

        service.run(BeanGraphExperiment.CIRCULAR_DEPENDENCY);

        List<TraceEvent> events = recorded(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(BeanGraphServiceImpl.class.getName());
            assertThat(event.methodName()).isEqualTo("circularDependency");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        assertThat(events.get(0).title()).isEqualTo("Constructor cycle fails to start; @Lazy on one side breaks it");
        assertThat(events.get(0).data()).containsOnlyKeys("beanGraph");
        assertThat(events.get(1).title()).isEqualTo("Checked 3 bean graph facts; 0 differ from the observed context");
        assertThat(events.get(1).data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(events.get(1))).hasSize(3);
        assertThat(calculationRows(events.get(1)).getFirst())
                .containsEntry("expression", "constructor cycle fails")
                .containsEntry("type", "String")
                .containsEntry("value", "BeanCurrentlyInCreationException")
                .containsEntry("expected", "BeanCurrentlyInCreationException")
                .containsEntry("exact", true);
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> BeanGraphExperiment.fromSlug("autowired-field"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Bean graph experiment");
    }

    private static BeanNode nodeByLabel(BeanGraph graph, String label) {
        return graph.nodes().stream()
                .filter(node -> node.label().equals(label))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No node with label: " + label));
    }

    private static Calculation calculation(BeanGraphResult result, String expression) {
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

    @TestComponent
    @RestController
    static class RaceController {

        private final RaceService service;

        RaceController(RaceService service) {
            this.service = service;
        }
    }

    @TestComponent
    @Service
    static class RaceService {}
}
