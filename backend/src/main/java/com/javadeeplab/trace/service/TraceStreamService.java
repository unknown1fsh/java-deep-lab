package com.javadeeplab.trace.service;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.model.TraceEvent;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Pushes trace events to browsers over Server-Sent Events.
 * <p>
 * Design (docs/LEARNING_TRACE_ENGINE.md §4):
 * <ul>
 *   <li>Request threads only {@link #publish(TraceEvent) enqueue}; they never block on a slow browser.</li>
 *   <li>A single dispatcher thread drains the bounded queue (oldest event dropped on overflow).</li>
 *   <li>Each lab session has a bounded replay buffer so a reconnecting EventSource can send
 *       {@code Last-Event-ID} and receive what it missed.</li>
 * </ul>
 */
@Component
public class TraceStreamService {

    public static final String ALL_CHANNEL = "all";
    private static final Logger log = LoggerFactory.getLogger(TraceStreamService.class);

    private final TraceProperties properties;
    private final BlockingQueue<TraceEvent> queue;
    private final Map<String, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final Map<String, Deque<TraceEvent>> replayBuffers = new ConcurrentHashMap<>();
    private final AtomicLong droppedEvents = new AtomicLong();
    private volatile boolean running = true;
    private Thread dispatcher;

    public TraceStreamService(TraceProperties properties) {
        this.properties = properties;
        this.queue = new ArrayBlockingQueue<>(properties.streamQueueCapacity());
    }

    @PostConstruct
    void startDispatcher() {
        dispatcher =
                Thread.ofPlatform().name("trace-sse-dispatcher").daemon(true).start(this::dispatchLoop);
    }

    @PreDestroy
    void stop() {
        running = false;
        if (dispatcher != null) {
            dispatcher.interrupt();
        }
        subscribers.values().forEach(set -> set.forEach(SseEmitter::complete));
    }

    public void publish(TraceEvent event) {
        while (!queue.offer(event)) {
            queue.poll();
            droppedEvents.incrementAndGet();
        }
    }

    public SseEmitter subscribe(String channel, Long lastEventId) {
        SseEmitter emitter = new SseEmitter(properties.emitterTimeout().toMillis());
        Set<SseEmitter> channelSubscribers = subscribers.computeIfAbsent(channel, key -> new CopyOnWriteArraySet<>());
        channelSubscribers.add(emitter);
        Runnable remove = () -> channelSubscribers.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(ex -> remove.run());

        send(
                emitter,
                SseEmitter.event()
                        .name("ready")
                        .data(
                                Map.of(
                                        "channel",
                                        channel,
                                        "serverTime",
                                        Instant.now().toString()),
                                MediaType.APPLICATION_JSON));
        if (lastEventId != null && !ALL_CHANNEL.equals(channel)) {
            replay(emitter, channel, lastEventId);
        }
        return emitter;
    }

    public long droppedEvents() {
        return droppedEvents.get();
    }

    public int activeSubscribers() {
        return subscribers.values().stream().mapToInt(Set::size).sum();
    }

    /** Keeps proxies from closing idle connections and detects dead browsers. */
    @Scheduled(fixedDelayString = "${lab.trace.heartbeat-interval:15s}")
    public void heartbeat() {
        subscribers.forEach((channel, set) ->
                set.forEach(emitter -> send(emitter, SseEmitter.event().comment("heartbeat"))));
    }

    private void dispatchLoop() {
        while (running) {
            try {
                TraceEvent event = queue.poll(1, TimeUnit.SECONDS);
                if (event != null) {
                    dispatch(event);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException ex) {
                log.warn("Trace dispatch failed: {}", ex.toString());
            }
        }
    }

    private void dispatch(TraceEvent event) {
        String channel = event.labSessionId();
        Deque<TraceEvent> buffer = replayBuffers.computeIfAbsent(channel, key -> new ArrayDeque<>());
        synchronized (buffer) {
            buffer.addLast(event);
            while (buffer.size() > properties.replayBufferSize()) {
                buffer.pollFirst();
            }
        }
        sendToChannel(channel, event);
        sendToChannel(ALL_CHANNEL, event);
    }

    private void sendToChannel(String channel, TraceEvent event) {
        Set<SseEmitter> set = subscribers.get(channel);
        if (set == null) {
            return;
        }
        for (SseEmitter emitter : set) {
            send(emitter, toSse(event));
        }
    }

    private void replay(SseEmitter emitter, String channel, long lastEventId) {
        Deque<TraceEvent> buffer = replayBuffers.get(channel);
        if (buffer == null) {
            return;
        }
        List<TraceEvent> missed;
        synchronized (buffer) {
            missed = buffer.stream().filter(e -> e.id() > lastEventId).toList();
        }
        missed.forEach(e -> send(emitter, toSse(e)));
    }

    private static SseEmitter.SseEventBuilder toSse(TraceEvent event) {
        return SseEmitter.event().id(Long.toString(event.id())).name("trace").data(event, MediaType.APPLICATION_JSON);
    }

    /** SseEmitter is not thread-safe: heartbeat and dispatcher may write concurrently. */
    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        synchronized (emitter) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException ex) {
                emitter.completeWithError(ex);
            }
        }
    }
}
