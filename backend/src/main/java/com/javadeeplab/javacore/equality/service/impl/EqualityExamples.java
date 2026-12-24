package com.javadeeplab.javacore.equality.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The Java code each experiment runs, kept small so the source panel can show it whole. Every method computes its
 * values when it is called; the expected values are what equals and hashCode promise.
 */
final class EqualityExamples {

    /** One expression, the value the JVM produced for it, and the expected value. */
    record Line(String expression, Object value, String expected) {}

    private EqualityExamples() {}

    static List<Line> noOverride() {
        PlainPoint p1 = new PlainPoint(1, 2);
        PlainPoint p2 = new PlainPoint(1, 2);
        Set<PlainPoint> set = new HashSet<>();
        set.add(p1);
        set.add(p2);
        return List.of(
                new Line("new PlainPoint(1, 2).equals(new PlainPoint(1, 2))", p1.equals(p2), "true"),
                new Line("set.add(p1); set.add(p2); set.size()", set.size(), "1"),
                new Line("set.contains(new PlainPoint(1, 2))", set.contains(new PlainPoint(1, 2)), "true"));
    }

    static List<Line> equalsOnly() {
        EqualsOnlyPoint p1 = new EqualsOnlyPoint(1, 2);
        EqualsOnlyPoint p2 = new EqualsOnlyPoint(1, 2);
        Set<EqualsOnlyPoint> set = new HashSet<>();
        set.add(p1);
        set.add(p2);
        return List.of(
                new Line("new EqualsOnlyPoint(1, 2).equals(new EqualsOnlyPoint(1, 2))", p1.equals(p2), "true"),
                new Line("p1.hashCode() == p2.hashCode()", p1.hashCode() == p2.hashCode(), "true"),
                new Line("set.add(p1); set.add(p2); set.size()", set.size(), "1"),
                new Line("set.contains(new EqualsOnlyPoint(1, 2))", set.contains(new EqualsOnlyPoint(1, 2)), "true"));
    }

    static List<Line> equalsAndHashCode() {
        FullPoint p1 = new FullPoint(1, 2);
        FullPoint p2 = new FullPoint(1, 2);
        Set<FullPoint> set = new HashSet<>();
        set.add(p1);
        set.add(p2);
        return List.of(
                new Line("new FullPoint(1, 2).equals(new FullPoint(1, 2))", p1.equals(p2), "true"),
                new Line("p1.hashCode() == p2.hashCode()", p1.hashCode() == p2.hashCode(), "true"),
                new Line("set.add(p1); set.add(p2); set.size()", set.size(), "1"),
                new Line("set.contains(new FullPoint(1, 2))", set.contains(new FullPoint(1, 2)), "true"));
    }

    static List<Line> recordPoint() {
        Point p1 = new Point(1, 2);
        Point p2 = new Point(1, 2);
        Set<Point> set = new HashSet<>();
        set.add(p1);
        set.add(p2);
        return List.of(
                new Line("new Point(1, 2).equals(new Point(1, 2))", p1.equals(p2), "true"),
                new Line("p1.hashCode() == p2.hashCode()", p1.hashCode() == p2.hashCode(), "true"),
                new Line("set.add(p1); set.add(p2); set.size()", set.size(), "1"),
                new Line("set.contains(new Point(1, 2))", set.contains(new Point(1, 2)), "true"));
    }

    static List<Line> mutableKey() {
        MutablePoint p = new MutablePoint(1, 2);
        Set<MutablePoint> set = new HashSet<>();
        set.add(p);
        p.x = 5;
        boolean removed = set.remove(p);
        return List.of(
                new Line("p.x = 5; set.contains(p)   // p was added with x = 1", set.contains(p), "true"),
                new Line("set.remove(p)", removed, "true"),
                new Line("set.size()", set.size(), "0"),
                new Line("set.stream().anyMatch(e -> e == p)", set.stream().anyMatch(e -> e == p), null));
    }

    static List<Line> constantHashCode() {
        Set<ConstantHashPoint> set = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            set.add(new ConstantHashPoint(i, i));
        }
        return List.of(
                new Line("for 1000 points: set.add(new ConstantHashPoint(i, i)); set.size()", set.size(), "1000"),
                new Line(
                        "set.contains(new ConstantHashPoint(500, 500))",
                        set.contains(new ConstantHashPoint(500, 500)),
                        "true"),
                new Line(
                        "set.stream().map(Object::hashCode).distinct().count()",
                        set.stream().map(Object::hashCode).distinct().count(),
                        null));
    }

    /** No equals or hashCode: identity comes from Object. */
    static final class PlainPoint {
        final int x;
        final int y;

        PlainPoint(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }

    /** equals compares the fields; hashCode is still Object's identity hash. */
    static final class EqualsOnlyPoint {
        final int x;
        final int y;

        EqualsOnlyPoint(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EqualsOnlyPoint point && point.x == x && point.y == y;
        }
    }

    /** Both equals and hashCode compare the fields. */
    static final class FullPoint {
        final int x;
        final int y;

        FullPoint(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof FullPoint point && point.x == x && point.y == y;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y);
        }
    }

    /** A record writes equals and hashCode from its components. */
    record Point(int x, int y) {}

    /** Correct equals and hashCode, but the fields they use can change after insertion. */
    static final class MutablePoint {
        int x;
        int y;

        MutablePoint(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof MutablePoint point && point.x == x && point.y == y;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y);
        }
    }

    /** Correct equals, but every instance returns the same hashCode. */
    static final class ConstantHashPoint {
        final int x;
        final int y;

        ConstantHashPoint(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ConstantHashPoint point && point.x == x && point.y == y;
        }

        @Override
        public int hashCode() {
            return 42;
        }
    }
}
