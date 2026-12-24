package com.javadeeplab.database.specification.service.impl;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/**
 * Counts SQL from the Learning Trace Engine itself. {@code JdbcTraceListener} sits behind the datasource-proxy that
 * wraps the Hikari pool and records one {@code SQL} event for every statement that actually reaches the PostgreSQL
 * driver; {@code TraceRecorder} increments the thread-local {@link TraceContext#getSqlCount()} for each of them. The
 * meter reads the counter before the experiment starts and subtracts that baseline when it ends, so only the
 * statements executed by this experiment on this request thread are counted. The sample strings are the SQL of the
 * same trace events in execution order. Outside a traced request no SQL event is recorded at all, so the meter
 * honestly reports 0 statements and an empty sample.
 */
@Component("specificationTraceSqlCounter")
class TraceSqlCounter implements SqlCounter {

    static final int SAMPLE_LIMIT = 3;
    static final int SQL_LENGTH_LIMIT = 300;

    private final TraceStore traceStore;

    TraceSqlCounter(TraceStore traceStore) {
        this.traceStore = traceStore;
    }

    @Override
    public Meter start() {
        Optional<TraceContext> current = TraceContextHolder.current();
        if (current.isEmpty()) {
            return new Meter() {
                @Override
                public int statements() {
                    return 0;
                }

                @Override
                public List<String> sample() {
                    return List.of();
                }
            };
        }
        TraceContext context = current.get();
        String traceId = context.getTraceId();
        int statementsBefore = context.getSqlCount().get();
        int eventsBefore =
                sqlEvents(traceStore.events(traceId).orElse(List.of())).size();
        return new Meter() {
            @Override
            public int statements() {
                return context.getSqlCount().get() - statementsBefore;
            }

            @Override
            public List<String> sample() {
                return sqlEvents(traceStore.events(traceId).orElse(List.of())).stream()
                        .skip(eventsBefore)
                        .map(TraceEvent::sqlStatement)
                        .filter(sql -> sql != null)
                        .limit(SAMPLE_LIMIT)
                        .map(TraceSqlCounter::truncate)
                        .toList();
            }
        };
    }

    private static List<TraceEvent> sqlEvents(List<TraceEvent> events) {
        return events.stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .toList();
    }

    private static String truncate(String sql) {
        return sql.length() <= SQL_LENGTH_LIMIT ? sql : sql.substring(0, SQL_LENGTH_LIMIT);
    }
}
