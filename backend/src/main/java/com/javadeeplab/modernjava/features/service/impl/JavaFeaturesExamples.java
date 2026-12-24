package com.javadeeplab.modernjava.features.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * The code each experiment runs, kept small so the source panel can show it whole. Java 21 features (record
 * patterns, pattern matching for switch, when guards and sequenced collections) are used directly because the lab
 * targets Java 21; Java 24 and 25 APIs go through {@link FeatureProbe} and report themselves unavailable on an older
 * JVM. Every method computes its values when it is called and snapshots mutable collections so later changes do not
 * rewrite earlier rows.
 */
final class JavaFeaturesExamples {

    /**
     * One expression, the value the JVM produced for it, the expected value and whether the row is correct
     * ({@code null} when the row only informs). Rows default to {@code expected.equals(String.valueOf(value))}; an
     * unavailable API is a correct row even though its value and expected text differ.
     */
    record Line(String expression, Object value, String expected, Boolean exact) {

        Line(String expression, Object value, String expected) {
            this(expression, value, expected, expected == null ? null : expected.equals(String.valueOf(value)));
        }
    }

    /** One API the runtime-version experiment probes, with the first Java release that has it as a final feature. */
    record Api(String className, int sinceFeature) {}

    static final List<Api> PROBED_APIS = List.of(
            new Api(FeatureProbe.SEQUENCED_COLLECTION, FeatureProbe.SEQUENCED_COLLECTION_SINCE),
            new Api(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE),
            new Api(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE));

    private static final String GATHERERS_EXPRESSION =
            "Stream.of(1, 2, 3, 4, 5, 6, 7).gather(Gatherers.windowFixed(3)).toList()";

    private static final String SCOPED_INSIDE_EXPRESSION = "ScopedValue.where(key, \"alice\").run(() -> key.get())";

    private static final String SCOPED_OUTSIDE_EXPRESSION = "key.isBound() outside run(...)";

    private JavaFeaturesExamples() {}

    /** Reports the running feature release, the vendor and which of the Java 21, 24 and 25 APIs exist here. */
    static List<Line> runtimeVersion() {
        int feature = FeatureProbe.runningFeature();
        List<Line> lines = new ArrayList<>();
        lines.add(new Line("Runtime.version().feature()", feature, null));
        lines.add(new Line("System.getProperty(\"java.vendor\")", System.getProperty("java.vendor", "unknown"), null));
        for (Api api : PROBED_APIS) {
            boolean present = FeatureProbe.hasApi(api.className(), api.sinceFeature());
            String expression = api.className() + " exists (Java " + api.sinceFeature() + "+)";
            lines.add(
                    present
                            ? new Line(expression, "present", "present", true)
                            : new Line(
                                    expression,
                                    "unavailable on Java " + feature,
                                    "needs Java " + api.sinceFeature(),
                                    true));
        }
        return List.copyOf(lines);
    }

    /** Classifies a sealed Shape with record deconstruction patterns and when guards. */
    static List<Line> patternMatching() {
        return List.of(
                new Line("classify(new Circle(5))", classify(new Circle(5)), "circle 5"),
                new Line("classify(new Circle(12))", classify(new Circle(12)), "large circle"),
                new Line("classify(new Rectangle(3, 4))", classify(new Rectangle(3, 4)), "rectangle 3x4"),
                new Line("classify(new Rectangle(4, 4))", classify(new Rectangle(4, 4)), "square rectangle 4"),
                new Line("classify(new Square(6))", classify(new Square(6)), "square 6"),
                new Line(
                        "Shape.class.getPermittedSubclasses().length",
                        Shape.class.getPermittedSubclasses().length,
                        "3"));
    }

    /** Java 21 pattern matching for switch over a sealed interface; adding a shape breaks compilation until handled. */
    static String classify(Shape shape) {
        return switch (shape) {
            case Circle(int radius) when radius > 10 -> "large circle";
            case Circle(int radius) -> "circle " + radius;
            case Rectangle(int width, int height) when width == height -> "square rectangle " + width;
            case Rectangle(int width, int height) -> "rectangle " + width + "x" + height;
            case Square(int side) -> "square " + side;
        };
    }

    /** getFirst/getLast/reversed/addFirst on List, LinkedHashSet and LinkedHashMap next to the pre-21 ways. */
    static List<Line> sequencedCollections() {
        List<Integer> list = new ArrayList<>(List.of(10, 20, 30));
        LinkedHashSet<String> set = new LinkedHashSet<>(List.of("b", "a", "c"));
        LinkedHashMap<String, Integer> map = new LinkedHashMap<>();
        map.put("one", 1);
        map.put("two", 2);
        map.put("three", 3);

        List<Line> lines = new ArrayList<>();
        lines.add(new Line("list = new ArrayList<>(List.of(10, 20, 30))", new ArrayList<>(list), "[10, 20, 30]"));
        lines.add(new Line("list.getFirst()", list.getFirst(), "10"));
        lines.add(new Line("list.getLast()", list.getLast(), "30"));
        lines.add(new Line("list.get(0) // before Java 21", list.get(0), "10"));
        lines.add(new Line("list.get(list.size() - 1) // before Java 21", list.get(list.size() - 1), "30"));
        lines.add(new Line("new ArrayList<>(list.reversed())", new ArrayList<>(list.reversed()), "[30, 20, 10]"));
        list.addFirst(0);
        lines.add(new Line("list.addFirst(0); list", new ArrayList<>(list), "[0, 10, 20, 30]"));

        lines.add(new Line(
                "set = new LinkedHashSet<>(List.of(\"b\", \"a\", \"c\"))", new LinkedHashSet<>(set), "[b, a, c]"));
        lines.add(new Line("set.getFirst()", set.getFirst(), "b"));
        lines.add(new Line("set.getLast()", set.getLast(), "c"));
        lines.add(new Line(
                "set.iterator().next() // before Java 21", set.iterator().next(), "b"));
        lines.add(new Line("new LinkedHashSet<>(set.reversed())", new LinkedHashSet<>(set.reversed()), "[c, a, b]"));
        set.addFirst("z");
        lines.add(new Line("set.addFirst(\"z\"); set", new LinkedHashSet<>(set), "[z, b, a, c]"));

        lines.add(new Line("map.put(\"three\", 3); map", new LinkedHashMap<>(map), "{one=1, two=2, three=3}"));
        lines.add(new Line("map.firstEntry()", map.firstEntry(), "one=1"));
        lines.add(new Line("map.lastEntry()", map.lastEntry(), "three=3"));
        lines.add(new Line(
                "map.keySet().iterator().next() // before Java 21",
                map.keySet().iterator().next(),
                "one"));
        lines.add(new Line(
                "new LinkedHashMap<>(map.reversed())", new LinkedHashMap<>(map.reversed()), "{three=3, two=2, one=1}"));
        lines.add(new Line("map.pollLastEntry()", map.pollLastEntry(), "three=3"));
        lines.add(new Line("map after pollLastEntry(); map", new LinkedHashMap<>(map), "{one=1, two=2}"));
        return List.copyOf(lines);
    }

    /** Gatherers.windowFixed(3) on 1..7 when this JVM is Java 24+, otherwise the honest unavailable row. */
    static List<Line> streamGatherers() {
        int feature = FeatureProbe.runningFeature();
        if (!FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE)) {
            return List.of(new Line(
                    GATHERERS_EXPRESSION,
                    "unavailable on Java " + feature,
                    "needs Java " + FeatureProbe.GATHERERS_SINCE,
                    true));
        }
        List<List<Integer>> windows = FeatureProbe.fixedWindows(List.of(1, 2, 3, 4, 5, 6, 7), 3);
        return List.of(new Line(GATHERERS_EXPRESSION, windows, "[[1, 2, 3], [4, 5, 6], [7]]"));
    }

    /** ScopedValue.where(key, "alice").run(...) when this JVM is Java 25+, otherwise unavailable rows. */
    static List<Line> scopedValues() {
        int feature = FeatureProbe.runningFeature();
        if (!FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE)) {
            String unavailable = "unavailable on Java " + feature;
            String needed = "needs Java " + FeatureProbe.SCOPED_VALUE_SINCE;
            return List.of(
                    new Line(SCOPED_INSIDE_EXPRESSION, unavailable, needed, true),
                    new Line(SCOPED_OUTSIDE_EXPRESSION, unavailable, needed, true));
        }
        FeatureProbe.ScopedResult scoped = FeatureProbe.scopedValue("alice");
        return List.of(
                new Line(SCOPED_INSIDE_EXPRESSION, scoped.inside(), "alice"),
                new Line(SCOPED_OUTSIDE_EXPRESSION, scoped.boundOutside(), "false"));
    }

    /** A sealed interface: only the three records below may implement it. */
    sealed interface Shape permits Circle, Rectangle, Square {}

    /** A circle with an int radius. */
    record Circle(int radius) implements Shape {}

    /** A rectangle with int width and height. */
    record Rectangle(int width, int height) implements Shape {}

    /** A square with an int side. */
    record Square(int side) implements Shape {}
}
