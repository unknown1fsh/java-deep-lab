package com.javadeeplab.modernjava.features.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult;
import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult.Calculation;
import com.javadeeplab.modernjava.features.model.JavaFeaturesExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class JavaFeaturesServiceImplTest {

    private static final int FEATURE = Runtime.version().feature();

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final JavaFeaturesServiceImpl service = new JavaFeaturesServiceImpl(recorder);

    @Test
    void runtimeVersionReportsTheRunningJvmAndProbedApis() {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.RUNTIME_VERSION);
        String vendor = System.getProperty("java.vendor", "unknown");

        assertThat(result.experiment()).isEqualTo("runtime-version");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "Runtime.version().feature()",
                        "System.getProperty(\"java.vendor\")",
                        "java.util.SequencedCollection exists (Java 21+)",
                        "java.util.stream.Gatherers exists (Java 24+)",
                        "java.lang.ScopedValue exists (Java 25+)");
        assertThat(result.calculations().get(0))
                .isEqualTo(
                        new Calculation("Runtime.version().feature()", "Integer", String.valueOf(FEATURE), null, null));
        assertThat(result.calculations().get(1).type()).isEqualTo("String");
        assertThat(result.calculations().get(1).value()).isEqualTo(vendor);
        assertThat(result.calculations().get(1).expected()).isNull();
        assertThat(result.calculations().get(1).exact()).isNull();
        assertThat(result.calculations().get(2))
                .isEqualTo(new Calculation(
                        "java.util.SequencedCollection exists (Java 21+)", "String", "present", "present", true));
        if (FEATURE >= 24) {
            assertThat(result.calculations().get(3))
                    .isEqualTo(new Calculation(
                            "java.util.stream.Gatherers exists (Java 24+)", "String", "present", "present", true));
        } else {
            assertThat(result.calculations().get(3))
                    .isEqualTo(new Calculation(
                            "java.util.stream.Gatherers exists (Java 24+)",
                            "String",
                            "unavailable on Java " + FEATURE,
                            "needs Java 24",
                            true));
        }
        if (FEATURE >= 25) {
            assertThat(result.calculations().get(4))
                    .isEqualTo(new Calculation(
                            "java.lang.ScopedValue exists (Java 25+)", "String", "present", "present", true));
        } else {
            assertThat(result.calculations().get(4))
                    .isEqualTo(new Calculation(
                            "java.lang.ScopedValue exists (Java 25+)",
                            "String",
                            "unavailable on Java " + FEATURE,
                            "needs Java 25",
                            true));
        }
        assertThat(result.calculations()).extracting(Calculation::exact).containsExactly(null, null, true, true, true);

        TraceEvent event = recorded(1).getFirst();
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(JavaFeaturesExamples.class.getName());
        assertThat(event.methodName()).isEqualTo("runtimeVersion");
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(event.title()).isEqualTo("Running on Java " + FEATURE + " (" + vendor + ")");
        assertThat(event.explanation())
                .isNotNull()
                .contains("Runtime.version().feature()")
                .contains("Class.forName");
        assertThat(event.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(event)).hasSize(5);
    }

    @Test
    void patternMatchingClassifiesSealedShapesWithRecordPatternsAndAWhenGuard() {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.PATTERN_MATCHING);

        assertThat(result.experiment()).isEqualTo("pattern-matching");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "classify(new Circle(5))",
                        "classify(new Circle(12))",
                        "classify(new Rectangle(3, 4))",
                        "classify(new Rectangle(4, 4))",
                        "classify(new Square(6))",
                        "Shape.class.getPermittedSubclasses().length");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly("circle 5", "large circle", "rectangle 3x4", "square rectangle 4", "square 6", "3");
        assertThat(result.calculations())
                .extracting(Calculation::expected)
                .containsExactly("circle 5", "large circle", "rectangle 3x4", "square rectangle 4", "square 6", "3");
        assertThat(result.calculations())
                .extracting(Calculation::type)
                .containsExactly("String", "String", "String", "String", "String", "Integer");
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        TraceEvent event = recorded(1).getFirst();
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("patternMatching");
        assertThat(event.title()).isEqualTo("Sealed shapes classified with record patterns and when guards");
        assertThat(event.explanation()).isNotNull().contains("sealed").contains("when");
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(calculationRows(event)).hasSize(6);
    }

    @Test
    void sequencedCollectionsShowsTheNewApiNextToThePre21Ways() {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.SEQUENCED_COLLECTIONS);

        assertThat(result.experiment()).isEqualTo("sequenced-collections");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "list = new ArrayList<>(List.of(10, 20, 30))",
                        "list.getFirst()",
                        "list.getLast()",
                        "list.get(0) // before Java 21",
                        "list.get(list.size() - 1) // before Java 21",
                        "new ArrayList<>(list.reversed())",
                        "list.addFirst(0); list",
                        "set = new LinkedHashSet<>(List.of(\"b\", \"a\", \"c\"))",
                        "set.getFirst()",
                        "set.getLast()",
                        "set.iterator().next() // before Java 21",
                        "new LinkedHashSet<>(set.reversed())",
                        "set.addFirst(\"z\"); set",
                        "map.put(\"three\", 3); map",
                        "map.firstEntry()",
                        "map.lastEntry()",
                        "map.keySet().iterator().next() // before Java 21",
                        "new LinkedHashMap<>(map.reversed())",
                        "map.pollLastEntry()",
                        "map after pollLastEntry(); map");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly(
                        "[10, 20, 30]",
                        "10",
                        "30",
                        "10",
                        "30",
                        "[30, 20, 10]",
                        "[0, 10, 20, 30]",
                        "[b, a, c]",
                        "b",
                        "c",
                        "b",
                        "[c, a, b]",
                        "[z, b, a, c]",
                        "{one=1, two=2, three=3}",
                        "one=1",
                        "three=3",
                        "one",
                        "{three=3, two=2, one=1}",
                        "three=3",
                        "{one=1, two=2}");
        assertThat(result.calculations())
                .extracting(Calculation::type)
                .containsExactly(
                        "List",
                        "Integer",
                        "Integer",
                        "Integer",
                        "Integer",
                        "List",
                        "List",
                        "Set",
                        "String",
                        "String",
                        "String",
                        "Set",
                        "Set",
                        "Map",
                        "Map.Entry",
                        "Map.Entry",
                        "String",
                        "Map",
                        "Map.Entry",
                        "Map");
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        TraceEvent event = recorded(1).getFirst();
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("sequencedCollections");
        assertThat(event.title()).isEqualTo("Sequenced collections: getFirst, getLast, reversed and addFirst observed");
        assertThat(event.explanation())
                .isNotNull()
                .contains("SequencedCollection")
                .contains("getFirst()");
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(calculationRows(event)).hasSize(20);
    }

    @Test
    void streamGatherersRunsWindowFixedOnJava24AndNewerAndReportsUnavailableBefore() {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.STREAM_GATHERERS);

        assertThat(result.experiment()).isEqualTo("stream-gatherers");
        assertThat(result.calculations()).hasSize(1);
        Calculation row = result.calculations().getFirst();
        assertThat(row.expression())
                .isEqualTo("Stream.of(1, 2, 3, 4, 5, 6, 7).gather(Gatherers.windowFixed(3)).toList()");
        TraceEvent event = recorded(1).getFirst();

        if (FEATURE >= 24) {
            assertThat(row.type()).isEqualTo("List");
            assertThat(row.value()).isEqualTo("[[1, 2, 3], [4, 5, 6], [7]]");
            assertThat(row.expected()).isEqualTo("[[1, 2, 3], [4, 5, 6], [7]]");
            assertThat(row.exact()).isTrue();
            assertThat(event.title()).isEqualTo("Gatherers.windowFixed(3) produced [[1, 2, 3], [4, 5, 6], [7]]");
            assertThat(event.explanation()).isNotNull().contains("Java 24").contains("reflection");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        } else {
            assertThat(row.type()).isEqualTo("String");
            assertThat(row.value()).isEqualTo("unavailable on Java " + FEATURE);
            assertThat(row.expected()).isEqualTo("needs Java 24");
            assertThat(row.exact()).isTrue();
            assertThat(event.title()).isEqualTo("Gatherers unavailable on Java " + FEATURE);
            assertThat(event.explanation())
                    .isNotNull()
                    .contains("unavailable on Java " + FEATURE)
                    .contains("needs Java 24");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        }
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("streamGatherers");
        assertThat(calculationRows(event)).hasSize(1);
    }

    @Test
    void scopedValuesRunsWhereRunOnJava25AndNewerAndReportsUnavailableBefore() {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.SCOPED_VALUES);

        assertThat(result.experiment()).isEqualTo("scoped-values");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "ScopedValue.where(key, \"alice\").run(() -> key.get())", "key.isBound() outside run(...)");
        TraceEvent event = recorded(1).getFirst();

        if (FEATURE >= 25) {
            assertThat(result.calculations()).extracting(Calculation::type).containsExactly("String", "Boolean");
            assertThat(result.calculations()).extracting(Calculation::value).containsExactly("alice", "false");
            assertThat(result.calculations()).extracting(Calculation::expected).containsExactly("alice", "false");
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
            assertThat(event.title()).isEqualTo("ScopedValue read \"alice\" inside run(); isBound outside is false");
            assertThat(event.explanation()).isNotNull().contains("Java 25").contains("isBound()");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        } else {
            assertThat(result.calculations()).extracting(Calculation::type).containsExactly("String", "String");
            assertThat(result.calculations())
                    .extracting(Calculation::value)
                    .containsExactly("unavailable on Java " + FEATURE, "unavailable on Java " + FEATURE);
            assertThat(result.calculations())
                    .extracting(Calculation::expected)
                    .containsExactly("needs Java 25", "needs Java 25");
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
            assertThat(event.title()).isEqualTo("ScopedValue unavailable on Java " + FEATURE);
            assertThat(event.explanation()).isNotNull().contains("Java 25").contains("preview");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        }
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("scopedValues");
        assertThat(calculationRows(event)).hasSize(2);
    }

    @ParameterizedTest(name = "{0} records one observed note with calculations")
    @CsvSource({
        "runtime-version, runtimeVersion",
        "pattern-matching, patternMatching",
        "sequenced-collections, sequencedCollections",
        "stream-gatherers, streamGatherers",
        "scoped-values, scopedValues"
    })
    void everyExperimentRecordsOneObservedNoteWithCalculationsInData(String slug, String methodName) {
        JavaFeaturesResult result = service.run(JavaFeaturesExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.calculations()).isNotEmpty();
        assertThat(result.calculations()).extracting(Calculation::exact).doesNotContain(false);

        TraceEvent event = recorded(1).getFirst();
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(JavaFeaturesExamples.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(event.explanation()).isNotBlank();
        assertThat(event.title()).isNotBlank();
        assertThat(event.data()).containsOnlyKeys("calculations");
        List<Map<String, Object>> lines = calculationRows(event);
        assertThat(lines).hasSize(result.calculations().size());
        assertThat(lines)
                .allSatisfy(
                        line -> assertThat(line).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
        assertThat(lines.getFirst().get("expression"))
                .isEqualTo(result.calculations().getFirst().expression());
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> JavaFeaturesExperiment.fromSlug("virtual-threads"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Java features experiment");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, Mockito.times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
