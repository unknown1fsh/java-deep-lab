package com.javadeeplab.collections.arraylist.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class CapacityModelTest {

    @Test
    void defaultGrowthReachesCapacity109WithSevenAllocationsAnd202Copies() {
        CapacityModel model = new CapacityModel();
        for (int i = 0; i < 100; i++) {
            model.add();
        }

        assertThat(model.growths())
                .containsExactly(
                        new CapacityModel.Growth(1, 0, 10, 0),
                        new CapacityModel.Growth(11, 10, 15, 10),
                        new CapacityModel.Growth(16, 15, 22, 15),
                        new CapacityModel.Growth(23, 22, 33, 22),
                        new CapacityModel.Growth(34, 33, 49, 33),
                        new CapacityModel.Growth(50, 49, 73, 49),
                        new CapacityModel.Growth(74, 73, 109, 73));
        assertThat(model.capacity()).isEqualTo(109);
        assertThat(model.size()).isEqualTo(100);
        assertThat(model.allocations()).isEqualTo(7);
        assertThat(model.copiedElements()).isEqualTo(202);
    }

    @Test
    void zeroCapacityGrowsOneStepAtATimeAndCopies25Elements() {
        CapacityModel model = new CapacityModel(0);
        for (int i = 0; i < 10; i++) {
            model.add();
        }

        assertThat(model.growths())
                .containsExactly(
                        new CapacityModel.Growth(1, 0, 1, 0),
                        new CapacityModel.Growth(2, 1, 2, 1),
                        new CapacityModel.Growth(3, 2, 3, 2),
                        new CapacityModel.Growth(4, 3, 4, 3),
                        new CapacityModel.Growth(5, 4, 6, 4),
                        new CapacityModel.Growth(7, 6, 9, 6),
                        new CapacityModel.Growth(10, 9, 13, 9));
        assertThat(model.capacity()).isEqualTo(13);
        assertThat(model.size()).isEqualTo(10);
        assertThat(model.allocations()).isEqualTo(7);
        assertThat(model.copiedElements()).isEqualTo(25);
    }

    @Test
    void presizedListNeverGrowsAndCopiesNothing() {
        CapacityModel model = new CapacityModel(100);
        for (int i = 0; i < 100; i++) {
            model.add();
        }

        assertThat(model.growths()).isEmpty();
        assertThat(model.capacity()).isEqualTo(100);
        assertThat(model.size()).isEqualTo(100);
        assertThat(model.allocations()).isZero();
        assertThat(model.copiedElements()).isZero();
    }

    @Test
    void ensureCapacity100AllocatesOnceBeforeTheFirstAdd() {
        CapacityModel model = new CapacityModel();
        model.ensureCapacity(100);
        assertThat(model.growths()).containsExactly(new CapacityModel.Growth(0, 0, 100, 0));
        assertThat(model.capacity()).isEqualTo(100);
        assertThat(model.size()).isZero();

        for (int i = 0; i < 100; i++) {
            model.add();
        }

        assertThat(model.growths()).hasSize(1);
        assertThat(model.capacity()).isEqualTo(100);
        assertThat(model.size()).isEqualTo(100);
        assertThat(model.allocations()).isEqualTo(1);
        assertThat(model.copiedElements()).isZero();
    }

    @Test
    void ensureCapacityIsANoOpOnADefaultEmptyListUpToTen() {
        CapacityModel model = new CapacityModel();
        model.ensureCapacity(0);
        model.ensureCapacity(10);

        assertThat(model.capacity()).isZero();
        assertThat(model.allocations()).isZero();
        assertThat(model.copiedElements()).isZero();

        model.ensureCapacity(11);
        assertThat(model.growths()).containsExactly(new CapacityModel.Growth(0, 0, 11, 0));
        assertThat(model.capacity()).isEqualTo(11);
    }

    @Test
    void ensureCapacityGrowsAnExplicitEmptyListFromZero() {
        CapacityModel model = new CapacityModel(0);
        model.ensureCapacity(5);

        assertThat(model.growths()).containsExactly(new CapacityModel.Growth(0, 0, 5, 0));
        assertThat(model.capacity()).isEqualTo(5);
    }

    @Test
    void growthFormulaUsesHalfTheOldCapacityForLargeValues() {
        CapacityModel preferred = new CapacityModel(10_000);
        preferred.ensureCapacity(10_001);
        assertThat(preferred.capacity()).isEqualTo(15_000);
        assertThat(preferred.growths()).containsExactly(new CapacityModel.Growth(0, 10_000, 15_000, 0));

        preferred.ensureCapacity(15_001);
        assertThat(preferred.capacity()).isEqualTo(22_500);

        CapacityModel minimum = new CapacityModel(1_000);
        minimum.ensureCapacity(1_600);
        assertThat(minimum.capacity()).isEqualTo(1_600);
        assertThat(minimum.growths()).containsExactly(new CapacityModel.Growth(0, 1_000, 1_600, 0));
    }

    @Test
    void removingFromTheEndNeverShrinksAndTrimToSizeCopiesTheRemainingElements() {
        CapacityModel model = new CapacityModel();
        for (int i = 0; i < 100; i++) {
            model.add();
        }
        for (int i = 0; i < 90; i++) {
            model.remove();
        }

        assertThat(model.size()).isEqualTo(10);
        assertThat(model.capacity()).isEqualTo(109);
        assertThat(model.allocations()).isEqualTo(7);
        assertThat(model.copiedElements()).isEqualTo(202);

        model.trimToSize();
        assertThat(model.growths().getLast()).isEqualTo(new CapacityModel.Growth(0, 109, 10, 10));
        assertThat(model.capacity()).isEqualTo(10);
        assertThat(model.size()).isEqualTo(10);
        assertThat(model.allocations()).isEqualTo(8);
        assertThat(model.copiedElements()).isEqualTo(212);

        List<CapacityModel.Growth> before = model.growths();
        model.trimToSize();
        assertThat(model.growths()).isEqualTo(before);
    }

    @Test
    void negativeInitialCapacityIsRejected() {
        assertThatThrownBy(() -> new CapacityModel(-1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("initialCapacity");
    }
}
