package com.javadeeplab.laboratory.spi;

/**
 * Implemented by feature modules that own a laboratory's data. The laboratory module depends only on this
 * interface, never on the feature modules (no cycles).
 */
public interface LaboratoryResetHandler {

    String laboratoryId();

    /** Restores the laboratory data to its seed state. Must be transactional and idempotent. */
    ResetResult reset();

    record ResetResult(String laboratoryId, String summary) {
    }
}
