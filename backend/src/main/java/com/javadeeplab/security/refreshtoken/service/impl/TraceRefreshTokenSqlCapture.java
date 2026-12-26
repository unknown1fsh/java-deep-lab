package com.javadeeplab.security.refreshtoken.service.impl;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

@Component("refreshTokenSqlCapture")
class TraceRefreshTokenSqlCapture implements RefreshTokenSqlCapture {

    private final TraceStore traceStore;

    TraceRefreshTokenSqlCapture(TraceStore traceStore) {
        this.traceStore = traceStore;
    }

    @Override
    public Meter start() {
        Optional<TraceContext> current = TraceContextHolder.current();
        if (current.isEmpty()) {
            return () -> List.of();
        }
        String traceId = current.get().getTraceId();
        int eventsBefore =
                sqlEvents(traceStore.events(traceId).orElse(List.of())).size();
        return () -> sqlEvents(traceStore.events(traceId).orElse(List.of())).stream()
                .skip(eventsBefore)
                .map(TraceEvent::sqlStatement)
                .filter(sql -> sql != null)
                .toList();
    }

    private static List<TraceEvent> sqlEvents(List<TraceEvent> events) {
        return events.stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .toList();
    }
}
