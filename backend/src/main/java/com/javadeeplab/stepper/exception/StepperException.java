package com.javadeeplab.stepper.exception;

/**
 * A control command that cannot be carried out. The channel sends {@link #getError()} to the client as an
 * {@code error} message; the connection stays open.
 */
public class StepperException extends RuntimeException {

    private final StepperError error;

    public StepperException(StepperError error, String message) {
        super(message);
        this.error = error;
    }

    public StepperError getError() {
        return error;
    }

    /** Machine-readable reasons; the frontend translates them. */
    public enum StepperError {
        INVALID_COMMAND,
        MESSAGE_TOO_LARGE,
        UNKNOWN_SCENARIO,
        /** Unknown run <b>or</b> a run owned by another connection: the two are indistinguishable on purpose. */
        RUN_NOT_FOUND,
        UNKNOWN_THREAD,
        THREAD_FINISHED,
        STEP_TIMEOUT,
        RUN_LIMIT,
        RATE_LIMITED,
        CAPACITY
    }
}
