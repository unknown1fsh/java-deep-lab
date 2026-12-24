package com.javadeeplab.springcore.beans.service.impl;

import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.beans.dto.BeanGraphResult;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanEdge;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanGraph;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.BeanNode;
import com.javadeeplab.springcore.beans.dto.BeanGraphResult.Calculation;
import com.javadeeplab.springcore.beans.model.BeanGraphExperiment;
import com.javadeeplab.springcore.beans.service.BeanGraphService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one bean graph experiment against the real running {@link ConfigurableListableBeanFactory} or a fresh child
 * context and records two {@code OBSERVED} notes: one with the observed graph in {@code data.beanGraph}, and a final
 * one with the checked facts in {@code data.calculations}.
 */
@Service
public class BeanGraphServiceImpl implements BeanGraphService {

    private static final String CLASS_NAME = BeanGraphServiceImpl.class.getName();
    private static final String LAB_PACKAGE = "com.javadeeplab.";
    private static final int MAX_NODES = 120;
    private static final Set<String> LAYERS =
            Set.of("controller", "service", "impl", "repository", "config", "configuration", "web");

    private final TraceRecorder recorder;
    private final ConfigurableListableBeanFactory beanFactory;

    public BeanGraphServiceImpl(TraceRecorder recorder, ConfigurableListableBeanFactory beanFactory) {
        this.recorder = recorder;
        this.beanFactory = beanFactory;
    }

    @Override
    public BeanGraphResult run(BeanGraphExperiment experiment) {
        String slug = experiment.slug();
        Observed observed = switch (experiment) {
            case APPLICATION_GRAPH -> applicationGraph();
            case BEAN_SCOPES -> beanScopes();
            case CIRCULAR_DEPENDENCY -> circularDependency();
        };
        BeanGraph graph = observed.graph();
        List<Calculation> calculations = observed.calculations();
        String methodName = methodName(experiment);

        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("sc01." + slug + ".title", titleArguments(experiment, graph)))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("sc01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("beanGraph", asMap(graph))));

        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("sc01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("sc01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(BeanGraphServiceImpl::asMap).toList())));
        return new BeanGraphResult(slug, graph, calculations);
    }

    /** Experiment 1: read the real running application context as a graph. */
    private Observed applicationGraph() {
        BeanGraph graph = buildGraph(beanFactory);
        // The controller depends on the RaceService interface; in the running context the bean behind it is the impl.
        boolean raceEdge = hasEdgeBetweenLabels(graph, "RaceController", Set.of("RaceService", "RaceServiceImpl"));
        boolean allSingleton = graph.nodes().stream().allMatch(node -> "singleton".equals(node.scope()));
        long sensitiveNodes = graph.nodes().stream()
                .filter(node -> mentionsSensitiveWord(node.id()) || mentionsSensitiveWord(node.label()))
                .count();
        List<Calculation> calculations = List.of(
                integer("beans in the laboratory graph", graph.nodeCount(), "> 0", graph.nodeCount() > 0),
                integer("edges between them", graph.edgeCount(), "> 0", graph.edgeCount() > 0),
                bool("RaceController depends on RaceService", raceEdge, true),
                bool("every included bean is a singleton", allSingleton, true),
                integer("identity or security nodes in the graph", (int) sensitiveNodes, "0", sensitiveNodes == 0));
        return new Observed(graph, calculations);
    }

    /** Experiment 2: singleton, prototype and the frozen prototype in a fresh child context. */
    private Observed beanScopes() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(
                    BeanDemoComponents.SingletonComponent.class,
                    BeanDemoComponents.PrototypeComponent.class,
                    BeanDemoComponents.PrototypeHolder.class,
                    BeanDemoComponents.ProviderHolder.class);
            context.refresh();

            BeanDemoComponents.SingletonComponent singleton =
                    context.getBean(BeanDemoComponents.SingletonComponent.class);
            boolean singletonSame = singleton == context.getBean(BeanDemoComponents.SingletonComponent.class);

            BeanDemoComponents.PrototypeComponent prototype =
                    context.getBean(BeanDemoComponents.PrototypeComponent.class);
            boolean prototypeSame = prototype == context.getBean(BeanDemoComponents.PrototypeComponent.class);

            BeanDemoComponents.PrototypeHolder holder = context.getBean(BeanDemoComponents.PrototypeHolder.class);
            boolean injectedPrototypeSame = holder.prototype() == holder.prototype();

            BeanDemoComponents.ProviderHolder providerHolder = context.getBean(BeanDemoComponents.ProviderHolder.class);
            boolean providerPrototypeSame = providerHolder.nextPrototype() == providerHolder.nextPrototype();

            BeanGraph graph = buildGraph(context.getBeanFactory());
            List<Calculation> calculations = List.of(
                    bool("singleton getBean twice returns the same instance", singletonSame, true),
                    bool("prototype getBean twice returns the same instance", prototypeSame, false),
                    bool(
                            "injected prototype seen twice through the holder is the same instance",
                            injectedPrototypeSame,
                            true),
                    bool("ObjectProvider.getObject() twice returns the same instance", providerPrototypeSame, false));
            return new Observed(graph, calculations);
        }
    }

    /** Experiment 3: a constructor cycle cannot start; {@code @Lazy} on one side lets it start. */
    private Observed circularDependency() {
        String failure = "none";
        try (AnnotationConfigApplicationContext failing = new AnnotationConfigApplicationContext()) {
            failing.register(BeanDemoComponents.CycleA.class, BeanDemoComponents.CycleB.class);
            try {
                failing.refresh();
            } catch (RuntimeException ex) {
                Throwable cycle = findCycle(ex);
                failure = cycle != null
                        ? cycle.getClass().getSimpleName()
                        : ex.getClass().getSimpleName();
            }
        }

        try (AnnotationConfigApplicationContext lazyContext = new AnnotationConfigApplicationContext()) {
            lazyContext.register(BeanDemoComponents.LazyCycleA.class, BeanDemoComponents.LazyCycleB.class);
            boolean started = false;
            try {
                lazyContext.refresh();
                started = lazyContext.isActive();
            } catch (RuntimeException ex) {
                // The lazy edge should let this context start; a failure is reported as a checked false row.
            }
            BeanGraph graph = buildGraph(lazyContext.getBeanFactory());
            boolean bothPresent = started
                    && graph.nodes().stream().anyMatch(node -> "LazyCycleA".equals(node.label()))
                    && graph.nodes().stream().anyMatch(node -> "LazyCycleB".equals(node.label()));
            List<Calculation> calculations = List.of(
                    string("constructor cycle fails", failure, "BeanCurrentlyInCreationException"),
                    bool("@Lazy on one side lets the constructor cycle start", started, true),
                    bool("both @Lazy cycle beans are registered", bothPresent, true));
            return new Observed(graph, calculations);
        }
    }

    private static Throwable findCycle(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof BeanCurrentlyInCreationException) {
                return current;
            }
            current = current.getCause();
        }
        return null;
    }

    /** Reads the included beans and the dependencies between them from a real bean factory. */
    private static BeanGraph buildGraph(ConfigurableListableBeanFactory factory) {
        Map<String, BeanNode> included = new LinkedHashMap<>();
        Map<String, Class<?>> includedTypes = new LinkedHashMap<>();
        for (String name : factory.getBeanDefinitionNames()) {
            Class<?> type;
            try {
                type = factory.getType(name);
            } catch (BeansException ex) {
                continue;
            }
            if (type == null) {
                continue;
            }
            Class<?> target = ClassUtils.getUserClass(type);
            // A bean defined by a lambda or anonymous class reveals its purpose only through its name, so the name
            // is checked as well as the class.
            if (!included(target) || mentionsSensitiveWord(name)) {
                continue;
            }
            includedTypes.put(name, target);
            included.put(
                    name,
                    new BeanNode(
                            name, labelOf(name, target), typeOf(target), moduleOf(target), scopeOf(factory, name)));
        }

        List<BeanNode> sortedNodes = new ArrayList<>(included.values());
        sortedNodes.sort(Comparator.comparing(BeanNode::module).thenComparing(BeanNode::id));
        boolean truncated = sortedNodes.size() > MAX_NODES;
        List<BeanNode> nodes = truncated ? List.copyOf(sortedNodes.subList(0, MAX_NODES)) : List.copyOf(sortedNodes);
        Set<String> retained = new LinkedHashSet<>();
        for (BeanNode node : nodes) {
            retained.add(node.id());
        }

        Set<BeanEdge> edgeSet = new LinkedHashSet<>();
        for (String name : included.keySet()) {
            if (!retained.contains(name)) {
                continue;
            }
            Set<String> dependencies = new LinkedHashSet<>(Arrays.asList(dependenciesOf(factory, name)));
            // A @Lazy constructor parameter is resolved later through a proxy, so Spring does not register it as a
            // resolved dependency; add that edge from the constructor signature instead.
            dependencies.addAll(lazyConstructorDependencies(includedTypes.get(name), includedTypes));
            for (String dependency : dependencies) {
                if (!dependency.equals(name) && retained.contains(dependency)) {
                    edgeSet.add(new BeanEdge(name, dependency));
                }
            }
        }
        List<BeanEdge> edges = new ArrayList<>(edgeSet);
        edges.sort(Comparator.comparing(BeanEdge::from).thenComparing(BeanEdge::to));
        return new BeanGraph(nodes, List.copyOf(edges), nodes.size(), edges.size(), truncated);
    }

    private static Set<String> lazyConstructorDependencies(Class<?> type, Map<String, Class<?>> includedTypes) {
        Set<String> result = new LinkedHashSet<>();
        if (type == null) {
            return result;
        }
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            for (Parameter parameter : constructor.getParameters()) {
                if (!parameter.isAnnotationPresent(Lazy.class)) {
                    continue;
                }
                for (Map.Entry<String, Class<?>> candidate : includedTypes.entrySet()) {
                    if (parameter.getType().isAssignableFrom(candidate.getValue())) {
                        result.add(candidate.getKey());
                    }
                }
            }
        }
        return result;
    }

    private static String[] dependenciesOf(ConfigurableListableBeanFactory factory, String name) {
        try {
            // Spring tracks both @DependsOn and resolved bean dependencies (constructor, setter, @Autowired).
            String[] dependencies = factory.getDependenciesForBean(name);
            return dependencies != null ? dependencies : new String[0];
        } catch (BeansException ex) {
            return new String[0];
        }
    }

    private static boolean included(Class<?> type) {
        String packageName = type.getPackageName();
        if (!packageName.startsWith(LAB_PACKAGE)) {
            return false;
        }
        if (hasSegment(packageName, "identity") || hasSegment(packageName, "security")) {
            return false;
        }
        if (mentionsSensitiveWord(type.getSimpleName())) {
            return false;
        }
        return !AnnotatedElementUtils.hasAnnotation(type, ConfigurationProperties.class);
    }

    /** The simple class name, or the bean name for lambda, anonymous and other generated classes. */
    static String labelOf(String beanName, Class<?> type) {
        String simpleName = type.getSimpleName();
        if (simpleName.isEmpty() || type.isSynthetic() || type.isHidden() || simpleName.contains("$$")) {
            return beanName;
        }
        return simpleName;
    }

    private static boolean hasSegment(String packageName, String segment) {
        return Arrays.asList(packageName.split("\\.")).contains(segment);
    }

    private static boolean mentionsSensitiveWord(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("security") || lower.contains("identity");
    }

    private static String moduleOf(Class<?> type) {
        String relative = type.getPackageName().substring(LAB_PACKAGE.length());
        String[] segments = relative.split("\\.");
        int end = segments.length;
        while (end > 1 && LAYERS.contains(segments[end - 1])) {
            end--;
        }
        return String.join(".", Arrays.copyOf(segments, end));
    }

    private static String typeOf(Class<?> type) {
        if (AnnotatedElementUtils.hasAnnotation(type, RestController.class)
                || AnnotatedElementUtils.hasAnnotation(type, Controller.class)) {
            return "CONTROLLER";
        }
        if (AnnotatedElementUtils.hasAnnotation(type, Service.class)) {
            return "SERVICE";
        }
        if (AnnotatedElementUtils.hasAnnotation(type, Repository.class)
                || (type.isInterface()
                        && org.springframework.data.repository.Repository.class.isAssignableFrom(type))) {
            return "REPOSITORY";
        }
        if (AnnotatedElementUtils.hasAnnotation(type, Configuration.class)) {
            return "CONFIGURATION";
        }
        return "COMPONENT";
    }

    private static String scopeOf(ConfigurableListableBeanFactory factory, String name) {
        if (factory.containsBeanDefinition(name)) {
            BeanDefinition definition = factory.getBeanDefinition(name);
            String scope = definition.getScope();
            if (scope != null && !scope.isBlank()) {
                return scope;
            }
        }
        return BeanDefinition.SCOPE_SINGLETON;
    }

    private static boolean hasEdgeBetweenLabels(BeanGraph graph, String fromLabel, Set<String> toLabels) {
        Set<String> fromIds = new LinkedHashSet<>();
        Set<String> toIds = new LinkedHashSet<>();
        for (BeanNode node : graph.nodes()) {
            if (fromLabel.equals(node.label())) {
                fromIds.add(node.id());
            }
            if (toLabels.contains(node.label())) {
                toIds.add(node.id());
            }
        }
        for (BeanEdge edge : graph.edges()) {
            if (fromIds.contains(edge.from()) && toIds.contains(edge.to())) {
                return true;
            }
        }
        return false;
    }

    private static Object[] titleArguments(BeanGraphExperiment experiment, BeanGraph graph) {
        return switch (experiment) {
            case APPLICATION_GRAPH -> new Object[] {graph.nodeCount(), graph.edgeCount()};
            case BEAN_SCOPES, CIRCULAR_DEPENDENCY -> new Object[0];
        };
    }

    private static String methodName(BeanGraphExperiment experiment) {
        return switch (experiment) {
            case APPLICATION_GRAPH -> "applicationGraph";
            case BEAN_SCOPES -> "beanScopes";
            case CIRCULAR_DEPENDENCY -> "circularDependency";
        };
    }

    private static Calculation integer(String expression, int value, String expected, boolean exact) {
        return new Calculation(expression, "Integer", String.valueOf(value), expected, exact);
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static Calculation string(String expression, String value, String expected) {
        return new Calculation(expression, "String", value, expected, expected.equals(value));
    }

    private static Map<String, Object> asMap(BeanGraph graph) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("nodes", graph.nodes().stream().map(BeanGraphServiceImpl::asMap).toList());
        map.put("edges", graph.edges().stream().map(BeanGraphServiceImpl::asMap).toList());
        map.put("nodeCount", graph.nodeCount());
        map.put("edgeCount", graph.edgeCount());
        map.put("truncated", graph.truncated());
        return map;
    }

    private static Map<String, Object> asMap(BeanNode node) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", node.id());
        map.put("label", node.label());
        map.put("type", node.type());
        map.put("module", node.module());
        map.put("scope", node.scope());
        return map;
    }

    private static Map<String, Object> asMap(BeanEdge edge) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("from", edge.from());
        map.put("to", edge.to());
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

    private record Observed(BeanGraph graph, List<Calculation> calculations) {}
}
