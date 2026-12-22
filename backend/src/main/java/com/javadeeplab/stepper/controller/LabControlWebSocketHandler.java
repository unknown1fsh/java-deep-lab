package com.javadeeplab.stepper.controller;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.javadeeplab.stepper.config.StepperProperties;
import com.javadeeplab.stepper.dto.ControlCommand;
import com.javadeeplab.stepper.dto.ControlMessage;
import com.javadeeplab.stepper.exception.StepperException;
import com.javadeeplab.stepper.exception.StepperException.StepperError;
import com.javadeeplab.stepper.service.StepperService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * WebSocket endpoint of the lab control channel (TE-05). It only translates JSON frames to {@link StepperService}
 * calls and results back to frames; ownership, limits and cleanup live in the service.
 * <p>
 * The WebSocket session id is the owner of every run the connection starts, so a run can only be controlled over
 * the connection that started it. Closing the connection stops its runs at once.
 */
@Component
public class LabControlWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(LabControlWebSocketHandler.class);
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final StepperService stepper;
    private final StepperProperties properties;
    private final ObjectMapper objectMapper;

    public LabControlWebSocketHandler(StepperService stepper, StepperProperties properties, ObjectMapper objectMapper) {
        this.stepper = stepper;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // Runs expire from the scheduler thread, so sends must be safe from more than one thread.
        WebSocketSession safe =
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES);
        sessions.put(session.getId(), safe);
        send(
                session.getId(),
                new ControlMessage.Ready(
                        stepper.scenarioIds(), stepper.idleTimeout().toSeconds()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        String connectionId = session.getId();
        ControlCommand command = null;
        try {
            if (message.getPayloadLength() > properties.maxMessageBytes()) {
                throw new StepperException(StepperError.MESSAGE_TOO_LARGE, "Command is too large");
            }
            command = parse(message.getPayload());
            send(connectionId, handle(connectionId, command));
        } catch (StepperException e) {
            send(connectionId, new ControlMessage.Error(e.getError().name(), e.getMessage(), runIdOf(command)));
        } catch (RuntimeException e) {
            // Never let an unexpected error close the connection: that would also stop the learner's other runs.
            log.warn("Lab control command failed on connection {}", connectionId, e);
            send(
                    connectionId,
                    new ControlMessage.Error(
                            StepperError.INVALID_COMMAND.name(), "Command could not be carried out", runIdOf(command)));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
        int stopped = stepper.disconnect(session.getId());
        if (stopped > 0) {
            log.debug("Connection {} closed; stopped {} lab run(s)", session.getId(), stopped);
        }
    }

    private Object handle(String connectionId, ControlCommand command) {
        String type = command.type() == null ? "" : command.type();
        return switch (type) {
            case ControlCommand.START ->
                new ControlMessage.State(stepper.start(
                        connectionId,
                        command.scenario(),
                        runId -> send(connectionId, ControlMessage.RunEnded.expired(runId))));
            case ControlCommand.STEP ->
                new ControlMessage.State(stepper.step(connectionId, command.runId(), command.thread()));
            case ControlCommand.CANCEL -> {
                stepper.cancel(connectionId, command.runId());
                yield ControlMessage.RunEnded.cancelled(command.runId());
            }
            default -> throw new StepperException(StepperError.INVALID_COMMAND, "Unknown command type: " + type);
        };
    }

    private ControlCommand parse(String payload) {
        try {
            ControlCommand command = objectMapper.readValue(payload, ControlCommand.class);
            if (command == null) {
                throw new StepperException(StepperError.INVALID_COMMAND, "Empty command");
            }
            return command;
        } catch (JacksonException e) {
            throw new StepperException(StepperError.INVALID_COMMAND, "Command is not valid JSON");
        }
    }

    private void send(String connectionId, Object payload) {
        WebSocketSession session = sessions.get(connectionId);
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(payload)));
        } catch (IOException | RuntimeException e) {
            log.debug("Could not send to connection {}", connectionId, e);
        }
    }

    private static String runIdOf(ControlCommand command) {
        return command == null ? null : command.runId();
    }
}
