package com.javadeeplab.concurrency.virtual.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Pure helper: reads the carrier platform thread's name out of a virtual thread's description. */
class CarrierNamesTest {

    @Test
    @Timeout(5)
    void readsTheCarrierNameAfterTheAtSign() {
        assertThat(CarrierNames.carrierOf("VirtualThread[#41]/runnable@ForkJoinPool-1-worker-3"))
                .contains("ForkJoinPool-1-worker-3");
        assertThat(CarrierNames.carrierOf("VirtualThread[#1]/running@ForkJoinPool-1-worker-0"))
                .contains("ForkJoinPool-1-worker-0");
    }

    @Test
    @Timeout(5)
    void ignoresDescriptionsWithoutACarrier() {
        assertThat(CarrierNames.carrierOf("VirtualThread[#41]/timed-waiting")).isEmpty();
        assertThat(CarrierNames.carrierOf("Thread[main,5,main]")).isEmpty();
        assertThat(CarrierNames.carrierOf("VirtualThread[#41]/runnable@")).isEmpty();
        assertThat(CarrierNames.carrierOf("VirtualThread[#41]/runnable@   ")).isEmpty();
        assertThat(CarrierNames.carrierOf("")).isEmpty();
        assertThat(CarrierNames.carrierOf(null)).isEmpty();
    }

    @Test
    @Timeout(5)
    void startsTheCarrierNameAtTheFirstAtSign() {
        assertThat(CarrierNames.carrierOf("@ForkJoinPool-1-worker-7")).contains("ForkJoinPool-1-worker-7");
    }
}
