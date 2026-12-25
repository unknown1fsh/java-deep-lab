package com.javadeeplab.database.deadlock.service.impl;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/**
 * Reads SQL statements from the Learning Trace Engine itself, like the optimistic lab's
 * {@code optimisticLockingSqlCapture}, the pessimistic lab's {@code pessimisticLockingSqlCapture} and the locking
 * strategies lab's {@code lockingStrategiesSqlCapture}: {@code JdbcTraceListener} sits behind the datasource-proxy
 * and records one {@code SQL} event per statement that reaches the PostgreSQL driver, including statements run on raw
 * JDBC connections taken from the application DataSource. A meter remembers how many SQL events the current trace
 * already had and returns only the statements recorded after that baseline. Outside a traced request no SQL event is
 * recorded, so the meter honestly returns an empty list.
 */
@Component("deadlockSqlCapture")
class TraceDeadlockSqlCapture implements DeadlockSqlCapture {

    private final TraceStore traceStore;

    TraceDeadlockSqlCapture(TraceStore traceStore) {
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
