package com.javadeeplab.concurrency.virtual.service.impl;

import java.util.Optional;

/** Reads the carrier platform thread's name out of a virtual thread's {@link Thread#toString()} description. */
final class CarrierNames {

    private CarrierNames() {}

    /**
     * The carrier name after {@code '@'} in a description such as
     * {@code VirtualThread[#41]/runnable@ForkJoinPool-1-worker-3}: the virtual thread is mounted on the platform
     * thread {@code ForkJoinPool-1-worker-3} at that moment.
     *
     * @param threadDescription the text of {@link Thread#toString()}, or {@code null}
     * @return the carrier name, or empty when the description has no {@code '@'} (for example an unmounted virtual
     *     thread such as {@code VirtualThread[#41]/timed-waiting}) or the name after it is blank
     */
    static Optional<String> carrierOf(String threadDescription) {
        if (threadDescription == null) {
            return Optional.empty();
        }
        int at = threadDescription.indexOf('@');
        if (at < 0 || at == threadDescription.length() - 1) {
            return Optional.empty();
        }
        String carrier = threadDescription.substring(at + 1).trim();
        return carrier.isEmpty() ? Optional.empty() : Optional.of(carrier);
    }
}
