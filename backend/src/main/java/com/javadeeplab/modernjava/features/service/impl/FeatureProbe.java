package com.javadeeplab.modernjava.features.service.impl;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Detects and calls Java 22+ APIs by reflection so the lab compiles for Java 21 and runs an API for real only when
 * the running JVM has it as a final feature. Nothing here fails when an API is missing: {@link #hasApi(String, int)}
 * gates every call, and an unexpected reflective failure is wrapped in {@link IllegalStateException}.
 *
 * <p>{@link #hasApi(String, int)} requires both the class and the running feature release, so a preview API from an
 * older release (ScopedValue in Java 24) is reported absent: this lab targets final APIs only.
 */
final class FeatureProbe {

    /** {@code java.util.SequencedCollection}, final in Java 21. */
    static final String SEQUENCED_COLLECTION = "java.util.SequencedCollection";

    static final int SEQUENCED_COLLECTION_SINCE = 21;

    /** {@code java.util.stream.Gatherers}, final in Java 24. */
    static final String GATHERERS = "java.util.stream.Gatherers";

    static final int GATHERERS_SINCE = 24;

    /** {@code java.lang.ScopedValue}, preview in Java 24 and final in Java 25. */
    static final String SCOPED_VALUE = "java.lang.ScopedValue";

    static final int SCOPED_VALUE_SINCE = 25;

    private static final String GATHERER = "java.util.stream.Gatherer";
    private static final String SCOPED_VALUE_CARRIER = "java.lang.ScopedValue$Carrier";

    private FeatureProbe() {}

    /** What {@code ScopedValue.where(key, value).run(...)} observed: the value read inside and isBound() outside. */
    record ScopedResult(String inside, boolean boundOutside) {}

    /** The running JVM's feature release, e.g. {@code 21} or {@code 25}. */
    static int runningFeature() {
        return Runtime.version().feature();
    }

    /** True when {@code className} can be loaded in this JVM. */
    static boolean classExists(String className) {
        try {
            Class.forName(className, false, FeatureProbe.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** True when the running JVM is at least {@code sinceFeature} and {@code className} exists in it. */
    static boolean hasApi(String className, int sinceFeature) {
        return runningFeature() >= sinceFeature && classExists(className);
    }

    /**
     * Runs {@code source.stream().gather(Gatherers.windowFixed(windowSize)).toList()} by reflection and returns the
     * windows as lists of ints, e.g. {@code [[1, 2, 3], [4, 5, 6], [7]]}. Requires Java 24+; callers must check
     * {@link #hasApi} with {@link #GATHERERS} first.
     */
    static List<List<Integer>> fixedWindows(List<Integer> source, int windowSize) {
        try {
            Class<?> gatherers = Class.forName(GATHERERS);
            Class<?> gatherer = Class.forName(GATHERER);
            Object windowFixed = gatherers.getMethod("windowFixed", int.class).invoke(null, windowSize);
            Object gathered = Stream.class.getMethod("gather", gatherer).invoke(source.stream(), windowFixed);
            List<?> windows = ((Stream<?>) gathered).toList();
            List<List<Integer>> result = new ArrayList<>();
            for (Object window : windows) {
                List<Integer> values = new ArrayList<>();
                for (Object value : (List<?>) window) {
                    values.add(((Number) value).intValue());
                }
                result.add(List.copyOf(values));
            }
            return List.copyOf(result);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Stream.gather(Gatherers.windowFixed) failed", e);
        }
    }

    /**
     * Runs {@code ScopedValue.where(key, value).run(() -> key.get())} by reflection and reads {@code key.isBound()}
     * before and after the run. Requires Java 25+; callers must check {@link #hasApi} with {@link #SCOPED_VALUE}
     * first.
     */
    static ScopedResult scopedValue(String value) {
        try {
            Class<?> scopedValueClass = Class.forName(SCOPED_VALUE);
            Class<?> carrierClass = Class.forName(SCOPED_VALUE_CARRIER);
            Object key = scopedValueClass.getMethod("newInstance").invoke(null);
            Method get = scopedValueClass.getMethod("get");
            Method isBound = scopedValueClass.getMethod("isBound");
            boolean boundBefore = (Boolean) isBound.invoke(key);
            Object carrier = scopedValueClass
                    .getMethod("where", scopedValueClass, Object.class)
                    .invoke(null, key, value);
            AtomicReference<String> inside = new AtomicReference<>();
            Runnable read = () -> {
                try {
                    inside.set((String) get.invoke(key));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("ScopedValue.get() failed inside run()", e);
                }
            };
            carrierClass.getMethod("run", Runnable.class).invoke(carrier, read);
            boolean boundAfter = (Boolean) isBound.invoke(key);
            return new ScopedResult(inside.get(), boundBefore || boundAfter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ScopedValue.where(...).run(...) failed", e);
        }
    }
}
