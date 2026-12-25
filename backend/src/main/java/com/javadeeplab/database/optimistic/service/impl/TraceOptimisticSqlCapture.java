package com.javadeeplab.database.optimistic.service.impl;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/**
 * Reads SQL statements from the Learning Trace Engine itself, like the N+1 lab's {@code TraceSqlCounter}:
 * {@code JdbcTraceListener} sits behind the datasource-proxy and records one {@code SQL} event per statement that
 * reaches the PostgreSQL driver. A meter remembers how many SQL events the current trace already had and returns only
 * the statements recorded after that baseline. Outside a traced request no SQL event is recorded, so the meter
 * honestly returns an empty list.
 */
@Component("optimisticLockingSqlCapture")
class TraceOptimisticSqlCapture implements OptimisticSqlCapture {

    private final TraceStore traceStore;

    TraceOptimisticSqlCapture(TraceStore traceStore) {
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
                .map(TraceOptimisticSqlCapture::statement)
                .toList();
    }

    private static List<TraceEvent> sqlEvents(List<TraceEvent> events) {
        return events.stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .toList();
    }

    private static SqlStatement statement(TraceEvent event) {
        Integer affectedRows = null;
        if (event.data() != null && event.data().get("affectedRows") instanceof Number number) {
            affectedRows = number.intValue();
        }
        return new SqlStatement(event.sqlStatement(), affectedRows);
    }
}
