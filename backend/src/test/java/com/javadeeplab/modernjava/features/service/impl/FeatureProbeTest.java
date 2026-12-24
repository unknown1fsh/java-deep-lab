package com.javadeeplab.modernjava.features.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class FeatureProbeTest {

    private static final int FEATURE = Runtime.version().feature();

    @Test
    void runningFeatureMatchesRuntimeVersion() {
        assertThat(FeatureProbe.runningFeature()).isEqualTo(Runtime.version().feature());
        assertThat(FeatureProbe.runningFeature()).isGreaterThanOrEqualTo(21);
    }

    @Test
    void classExistsFindsJavaBaseClassesAndRejectsUnknownNames() {
        assertThat(FeatureProbe.classExists("java.lang.String")).isTrue();
        assertThat(FeatureProbe.classExists(FeatureProbe.SEQUENCED_COLLECTION)).isTrue();
        assertThat(FeatureProbe.classExists("com.javadeeplab.DoesNotExist")).isFalse();

        if (FEATURE >= 24) {
            assertThat(FeatureProbe.classExists(FeatureProbe.GATHERERS)).isTrue();
        } else {
            assertThat(FeatureProbe.classExists(FeatureProbe.GATHERERS)).isFalse();
        }
    }

    @Test
    void hasApiRequiresBothTheClassAndItsFinalRelease() {
        assertThat(FeatureProbe.hasApi(FeatureProbe.SEQUENCED_COLLECTION, 21)).isTrue();
        assertThat(FeatureProbe.hasApi("java.lang.String", 99)).isFalse();
        assertThat(FeatureProbe.hasApi("com.javadeeplab.DoesNotExist", 21)).isFalse();

        if (FEATURE >= 24) {
            assertThat(FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE))
                    .isTrue();
        } else {
            assertThat(FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE))
                    .isFalse();
        }
        if (FEATURE >= 25) {
            assertThat(FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE))
                    .isTrue();
        } else {
            assertThat(FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE))
                    .isFalse();
        }
    }

    @Test
    void fixedWindowsRunsForRealOnJava24AndNewer() {
        if (FEATURE < 24) {
            assertThat(FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE))
                    .isFalse();
            return;
        }
        assertThat(FeatureProbe.hasApi(FeatureProbe.GATHERERS, FeatureProbe.GATHERERS_SINCE))
                .isTrue();
        assertThat(FeatureProbe.fixedWindows(List.of(1, 2, 3, 4, 5, 6, 7), 3))
                .containsExactly(List.of(1, 2, 3), List.of(4, 5, 6), List.of(7));
        assertThat(FeatureProbe.fixedWindows(List.of(1, 2, 3), 2)).containsExactly(List.of(1, 2), List.of(3));
    }

    @Test
    void scopedValueRunsForRealOnJava25AndNewer() {
        if (FEATURE < 25) {
            assertThat(FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE))
                    .isFalse();
            return;
        }
        assertThat(FeatureProbe.hasApi(FeatureProbe.SCOPED_VALUE, FeatureProbe.SCOPED_VALUE_SINCE))
                .isTrue();
        FeatureProbe.ScopedResult result = FeatureProbe.scopedValue("alice");
        assertThat(result.inside()).isEqualTo("alice");
        assertThat(result.boundOutside()).isFalse();

        FeatureProbe.ScopedResult other = FeatureProbe.scopedValue("bob");
        assertThat(other.inside()).isEqualTo("bob");
        assertThat(other.boundOutside()).isFalse();
    }
}
