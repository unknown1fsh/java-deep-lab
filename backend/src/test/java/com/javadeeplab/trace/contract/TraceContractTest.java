package com.javadeeplab.trace.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.model.TraceSummary;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract between the trace engine and the frontend ({@code frontend/src/types/trace.ts}).
 * <p>
 * The fixtures under {@code contract/trace/} are real exports of lab scenarios. They are serialized
 * here with the application's own Jackson configuration, so any change to the JSON shape of
 * {@link TraceEvent} / {@link TraceSummary} (renamed, removed, added or retyped field, new enum value)
 * fails this test. The frontend tests the same fixtures, so both sides must change together.
 * <p>
 * After an intentional change: update {@code contract/trace/enums.json} if enums changed, regenerate
 * the fixtures with {@code python scripts/contract/generate-trace-fixtures.py} and update the TypeScript types.
 */
@JsonTest
class TraceContractTest {

    private static final String FORMAT = "java-deep-lab-trace/v1";
    private static final String HOW_TO_FIX = "Trace JSON sözleşmesi değişti. Bilerek yaptıysan: "
            + "python scripts/contract/generate-trace-fixtures.py ile fixture'ları yeniden üret, "
            + "contract/trace/enums.json ve frontend/src/types/trace.ts'i güncelle.";

    @Autowired
    private JsonMapper mapper;

    static Path contractDir() {
        // Maven runs tests from backend/, IDEs may use the repository root: search upwards.
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve("contract/trace");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "contract/trace directory not found above " + Path.of("").toAbsolutePath());
    }

    static Stream<Path> fixtures() throws IOException {
        List<Path> files;
        try (Stream<Path> list = Files.list(contractDir().resolve("fixtures"))) {
            files = list.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertThat(files).as("trace fixtures").isNotEmpty();
        return files.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void fixtureRoundTripsWithoutAnyChange(Path fixture) throws IOException {
        JsonNode export = mapper.readTree(Files.readString(fixture));
        assertThat(export.get("format").asString()).isEqualTo(FORMAT);

        assertRoundTrip(export.get("summary"), TraceSummary.class, fixture.getFileName() + " summary");

        JsonNode events = export.get("events");
        assertThat(events.isArray() && !events.isEmpty()).as("events array").isTrue();
        for (JsonNode event : events) {
            assertRoundTrip(event, TraceEvent.class, fixture.getFileName() + " event #" + event.get("id"));
        }
    }

    @Test
    void enumsMatchTheSharedContract() throws IOException {
        JsonNode enums = mapper.readTree(Files.readString(contractDir().resolve("enums.json")));

        assertThat(names(EventType.values()))
                .as("eventType — " + HOW_TO_FIX)
                .isEqualTo(strings(enums.get("eventType")));
        assertThat(names(Layer.values())).as("layer — " + HOW_TO_FIX).isEqualTo(strings(enums.get("layer")));
        assertThat(names(TraceStatus.values())).as("status — " + HOW_TO_FIX).isEqualTo(strings(enums.get("status")));
        assertThat(names(ObservationType.values()))
                .as("observationType — " + HOW_TO_FIX)
                .isEqualTo(strings(enums.get("observationType")));
    }

    /** Deserialize with the real record, serialize back with the real mapper, and require identical JSON. */
    private <T> void assertRoundTrip(JsonNode expected, Class<T> type, String where) {
        T value = mapper.treeToValue(expected, type);
        // Re-parse from text so number node types (int vs long) compare like for like.
        JsonNode actual = mapper.readTree(mapper.writeValueAsString(value));

        Set<String> missing = new TreeSet<>(fieldNames(expected));
        missing.removeAll(fieldNames(actual));
        Set<String> added = new TreeSet<>(fieldNames(actual));
        added.removeAll(fieldNames(expected));
        assertThat(missing)
                .as(where + ": fixture'da olup " + type.getSimpleName() + "'da olmayan alanlar. " + HOW_TO_FIX)
                .isEmpty();
        assertThat(added)
                .as(where + ": " + type.getSimpleName() + "'a eklenip fixture'da olmayan alanlar. " + HOW_TO_FIX)
                .isEmpty();
        assertThat(actual)
                .as(where + ": alan değerleri/tipleri farklı. " + HOW_TO_FIX)
                .isEqualTo(mapper.readTree(expected.toString()));
    }

    private static Set<String> fieldNames(JsonNode node) {
        return new TreeSet<>(node.propertyNames());
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    private static List<String> strings(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }
}
