package com.javadeeplab.collections.hashmap.service.impl;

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

import com.javadeeplab.collections.hashmap.dto.HashMapResult;
import com.javadeeplab.collections.hashmap.dto.HashMapResult.Calculation;
import com.javadeeplab.collections.hashmap.model.HashMapExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class HashMapServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final HashMapServiceImpl service = new HashMapServiceImpl(recorder);

    @ParameterizedTest(name = "{0}: {1} puts into capacity {2}")
    @CsvSource({"index-math, 5, 16, 5, 0", "collision, 6, 16, 6, 0", "resize, 13, 32, 13, 1", "presized, 13, 32, 13, 0"
    })
    void eachExperimentTracesOneSimulatedNotePerKeyAndOneObservedCheck(
            String slug, int keys, int finalCapacity, int size, int resizes) {
        HashMapResult result = service.run(HashMapExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.finalCapacity()).isEqualTo(finalCapacity);
        assertThat(result.size()).isEqualTo(size);
        assertThat(result.resizes()).isEqualTo(resizes);
        assertThat(result.calculations()).hasSize(3);
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        List<TraceEvent> events = recorded(keys + 1);
        assertThat(events.subList(0, keys)).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.SIMULATED);
            assertThat(event.className()).isEqualTo(HashMapExamples.class.getName());
            assertThat(event.data()).containsKey("hashTable");
        });
        TraceEvent check = events.getLast();
        assertThat(check.eventType()).isEqualTo(EventType.NOTE);
        assertThat(check.layer()).isEqualTo(Layer.SERVICE);
        assertThat(check.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(check.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(check.data()).containsKey("calculations");
    }

    @Test
    void eachPutTitleNamesTheKeyAndBucket() {
        service.run(HashMapExperiment.INDEX_MATH);

        List<TraceEvent> events = recorded(6);
        assertThat(events.getFirst().title()).isEqualTo("put(apple) lands in bucket 1");
    }

    @Test
    void theThirteenthPutIsTheResizeAndCarriesTheSplitSnapshot() {
        HashMapResult result = service.run(HashMapExperiment.RESIZE);

        List<TraceEvent> events = recorded(14);
        assertThat(events.get(12).title()).isEqualTo("Load factor exceeded: table resized from 16 to 32");
        @SuppressWarnings("unchecked")
        Map<String, Object> hashTable =
                (Map<String, Object>) events.get(12).data().get("hashTable");
        assertThat(hashTable.get("capacity")).isEqualTo(32);
        assertThat(hashTable.get("threshold")).isEqualTo(24);
        assertThat(hashTable.get("loadFactor")).isEqualTo(0.75);
        assertThat(hashTable.get("size")).isEqualTo(13);
        assertThat(hashTable.get("resized")).isEqualTo(true);
        assertThat(hashTable.get("previousCapacity")).isEqualTo(16);
        assertThat(hashTable.get("highlight")).isEqualTo(0);
        assertThat(result.finalCapacity()).isEqualTo(32);
        assertThat(result.resizes()).isEqualTo(1);
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("map.size()", "map.get(0)", "map.get(96)");
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("13", "0", "12");
        assertThat(events.getLast().title()).isEqualTo("Checked 3 values on a real HashMap; 0 differ from the model");
    }

    @Test
    void thePresizedRunNeverResizes() {
        service.run(HashMapExperiment.PRESIZED);

        List<TraceEvent> events = recorded(14);
        for (TraceEvent event : events.subList(0, 13)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> hashTable = (Map<String, Object>) event.data().get("hashTable");
            assertThat(hashTable.get("capacity")).isEqualTo(32);
            assertThat(hashTable.get("threshold")).isEqualTo(24);
            assertThat(hashTable.get("resized")).isEqualTo(false);
            assertThat(hashTable.get("previousCapacity")).isNull();
        }
    }

    @Test
    void theFinalCheckRunsTheSameKeysOnARealHashMap() {
        HashMapResult result = service.run(HashMapExperiment.INDEX_MATH);

        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("map.size()", "map.get(\"apple\")", "map.get(\"elderberry\")");
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("5", "0", "4");
        assertThat(result.calculations()).extracting(Calculation::expected).containsExactly("5", "0", "4");
        assertThat(result.calculations()).extracting(Calculation::type).containsOnly("Integer");

        List<TraceEvent> events = recorded(6);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calculations =
                (List<Map<String, Object>>) events.getLast().data().get("calculations");
        assertThat(calculations)
                .extracting(line -> line.get("expression"))
                .containsExactly("map.size()", "map.get(\"apple\")", "map.get(\"elderberry\")");
        assertThat(calculations.getFirst()).containsOnlyKeys("expression", "type", "value", "expected", "exact");
    }

    @Test
    void theExplanationIsAddedToTheLastPutOnly() {
        service.run(HashMapExperiment.COLLISION);

        List<TraceEvent> events = recorded(7);
        assertThat(events.subList(0, 5))
                .allSatisfy(event -> assertThat(event.explanation()).isNull());
        assertThat(events.get(5).explanation()).contains("2112").contains("2031744");
        assertThat(events.getLast().explanation()).isNull();
    }

    @Test
    void hyphenatedSlugsNameTheMethodThatRan() {
        service.run(HashMapExperiment.INDEX_MATH);

        List<TraceEvent> events = recorded(6);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.methodName()).isEqualTo("indexMath");
            assertThat(event.className()).isEqualTo(HashMapExamples.class.getName());
        });
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> HashMapExperiment.fromSlug("bucket-list"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("HashMap experiment");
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
