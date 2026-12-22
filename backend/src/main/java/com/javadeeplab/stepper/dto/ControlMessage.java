package com.javadeeplab.stepper.dto;

import java.util.List;

import com.javadeeplab.stepper.model.RunSnapshot;

/** Messages the server sends. Each record serializes with a {@code type} field the client switches on. */
public final class ControlMessage {

    private ControlMessage() {}

    /** First message of every connection. */
    public record Ready(String type, List<String> scenarios, long idleTimeoutSeconds) {
        public Ready(List<String> scenarios, long idleTimeoutSeconds) {
            this("ready", scenarios, idleTimeoutSeconds);
        }
    }

    /** The run after {@code start} or {@code step}. */
    public record State(String type, RunSnapshot run) {
        public State(RunSnapshot run) {
            this("state", run);
        }
    }

    /** {@code cancelled} after a cancel command, {@code expired} when an abandoned run was cleaned up. */
    public record RunEnded(String type, String runId) {
        public static RunEnded cancelled(String runId) {
            return new RunEnded("cancelled", runId);
        }

        public static RunEnded expired(String runId) {
            return new RunEnded("expired", runId);
        }
    }

    /** A command that could not be carried out; the connection stays open. */
    public record Error(String type, String code, String message, String runId) {
        public Error(String code, String message, String runId) {
            this("error", code, message, runId);
        }
    }
}
