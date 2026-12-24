package com.javadeeplab.concurrency.virtual.service.impl;

import java.util.concurrent.Semaphore;

import org.springframework.stereotype.Component;

/**
 * Allows only one virtual threads experiment to run at a time across the whole application: the experiments start
 * hundreds of threads in the server JVM, and the live demo runs on a small 512 MB dyno. A second request is refused
 * with {@code 409 VIRTUAL_THREADS_LAB_BUSY} instead of doubling the thread footprint of the host.
 */
@Component
public class VirtualThreadsGuard {

    private final Semaphore slot = new Semaphore(1);

    /** Takes the single experiment slot without waiting. Package-private so tests can hold it. */
    boolean acquireSlot() {
        return slot.tryAcquire();
    }

    /** Frees the experiment slot. Package-private so tests can release a slot they took. */
    void releaseSlot() {
        slot.release();
    }
}
