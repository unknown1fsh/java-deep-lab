package com.javadeeplab.stepper.dto;

/**
 * A command from the client, one JSON text frame each.
 * <ul>
 *   <li>{@code {"type":"start","scenario":"lost-update"}}</li>
 *   <li>{@code {"type":"step","runId":"…","thread":"A"}}</li>
 *   <li>{@code {"type":"cancel","runId":"…"}}</li>
 * </ul>
 * See docs/LEARNING_TRACE_ENGINE.md, "Lab control channel (TE-05)".
 */
public record ControlCommand(String type, String scenario, String runId, String thread) {

    public static final String START = "start";
    public static final String STEP = "step";
    public static final String CANCEL = "cancel";
}
