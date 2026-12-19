package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.MethodExecutionListener;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;

/**
 * Real JDBC observation through datasource-proxy: every SQL statement that actually reaches the driver, with its
 * bound parameters, execution time and result, plus connection-level commit/rollback calls.
 */
public class JdbcTraceListener implements QueryExecutionListener, MethodExecutionListener {

    private static final Set<String> CONNECTION_METHODS = Set.of(
            "commit",
            "rollback",
            "setAutoCommit",
            "setReadOnly",
            "setTransactionIsolation",
            "setSavepoint",
            "releaseSavepoint");

    private final Supplier<TraceRecorder> recorderSupplier;

    /** Supplier: the DataSource is created before the recorder; resolve it lazily on first statement. */
    public JdbcTraceListener(Supplier<TraceRecorder> recorderSupplier) {
        this.recorderSupplier = recorderSupplier;
    }

    @Override
    public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        // only afterQuery is recorded: it has timing and result
    }

    @Override
    public void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        TraceRecorder recorder = recorderSupplier.get();
        if (!recorder.isActive()) {
            return;
        }
        for (QueryInfo query : queryInfoList) {
            String sql = query.getQuery();
            boolean sensitive = recorder.sanitizer().isSensitiveSql(sql);
            String params = sensitive ? "(gizlendi: hassas tablo/kolon)" : formatParameters(query);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("statementType", execInfo.getStatementType().name());
            data.put("batch", execInfo.isBatch());
            data.put("batchSize", execInfo.getBatchSize());
            data.put("success", execInfo.isSuccess());
            data.put("elapsedMillis", execInfo.getElapsedTime());
            data.put("connectionId", execInfo.getConnectionId());
            data.put("sqlKind", sqlKind(sql));
            Object result = execInfo.getResult();
            if (result instanceof Integer updated) {
                data.put("affectedRows", updated);
            }
            recorder.record(TraceRecorder.event(EventType.SQL, Layer.JDBC, sqlKind(sql) + " " + tableHint(sql))
                    .status(execInfo.isSuccess() ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                    .durationMicros(execInfo.getElapsedTime() * 1_000)
                    .sqlStatement(sql)
                    .queryParameters(params)
                    .className("java.sql.PreparedStatement")
                    .methodName(
                            execInfo.getMethod() == null
                                    ? "execute"
                                    : execInfo.getMethod().getName())
                    .outputSummary(execInfo.isSuccess() ? null : String.valueOf(execInfo.getThrowable()))
                    .data(data)
                    .explanation(
                            execInfo.isSuccess()
                                    ? "Hibernate'in ürettiği SQL, HikariCP bağlantısı üzerinden PostgreSQL JDBC driver'ına gitti."
                                    : "Veritabanı bu SQL'i reddetti: " + rootMessage(execInfo.getThrowable()))
                    .educationalNote(note(sql)));
        }
    }

    @Override
    public void beforeMethod(MethodExecutionContext executionContext) {
        // recorded after the call completes
    }

    @Override
    public void afterMethod(MethodExecutionContext context) {
        String method = context.getMethod().getName();
        TraceRecorder recorder = recorderSupplier.get();
        if (!recorder.isActive()
                || !CONNECTION_METHODS.contains(method)
                || !(context.getTarget() instanceof java.sql.Connection)) {
            return;
        }
        String args = context.getMethodArgs() == null ? "" : java.util.Arrays.toString(context.getMethodArgs());
        boolean failed = context.getThrown() != null;
        recorder.record(TraceRecorder.event(EventType.JDBC, Layer.DATABASE, "Connection." + method + args)
                .status(failed ? TraceStatus.FAILED : TraceStatus.INFO)
                .durationMicros(context.getElapsedTime() * 1_000)
                .className("java.sql.Connection")
                .methodName(method)
                .data(Map.of("method", method, "arguments", args))
                .explanation(
                        switch (method) {
                            case "commit" ->
                                "JDBC COMMIT veritabanına gönderildi. PostgreSQL değişiklikleri kalıcı yaptı.";
                            case "rollback" -> "JDBC ROLLBACK veritabanına gönderildi. PostgreSQL değişiklikleri attı.";
                            case "setAutoCommit" ->
                                "autoCommit değiştirildi; false = transaction'ı uygulama yönetiyor.";
                            case "setReadOnly" -> "Bağlantı read-only işaretlendi/işareti kaldırıldı.";
                            default -> "JDBC connection çağrısı: " + method;
                        }));
    }

    private static String formatParameters(QueryInfo query) {
        return query.getParametersList().stream()
                .map(operations -> operations.stream()
                        .sorted((a, b) -> Integer.compare(index(a), index(b)))
                        .map(op -> {
                            if ("setNull".equals(op.getMethod().getName())) {
                                return "NULL"; // args[1] is the java.sql.Types code, not a value
                            }
                            Object[] args = op.getArgs();
                            return args.length > 1 ? String.valueOf(args[1]) : "?";
                        })
                        .collect(Collectors.joining(", ", "[", "]")))
                .collect(Collectors.joining(" "));
    }

    private static int index(ParameterSetOperation operation) {
        Object first = operation.getArgs().length > 0 ? operation.getArgs()[0] : null;
        return first instanceof Integer i ? i : Integer.MAX_VALUE;
    }

    private static String sqlKind(String sql) {
        String trimmed = sql.stripLeading();
        int space = trimmed.indexOf(' ');
        return (space > 0 ? trimmed.substring(0, space) : trimmed).toUpperCase(Locale.ROOT);
    }

    private static String tableHint(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        for (String keyword : new String[] {" from ", "insert into ", "update ", "delete from ", "truncate "}) {
            int i = lower.indexOf(keyword);
            if (i >= 0) {
                String rest = lower.substring(i + keyword.length()).trim();
                int end = rest.indexOf(' ');
                return end > 0 ? rest.substring(0, end) : rest;
            }
        }
        return "";
    }

    private static String note(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        if (lower.startsWith("select count")) {
            return "Page<T> dönen sorgular toplam sayfa sayısı için ek bir COUNT sorgusu çalıştırır. "
                    + "Slice<T> kullanmak bu sorguyu kaldırır.";
        }
        if (lower.startsWith("insert")) {
            return "IDENTITY id stratejisinde Hibernate INSERT'i persist() anında çalıştırmak zorundadır (id'yi öğrenmek için); "
                    + "bu yüzden JDBC batch insert devre dışı kalır.";
        }
        if (lower.startsWith("update") && lower.contains("version")) {
            return "WHERE ... AND version=? : @Version optimistic locking. Etkilenen satır 0 ise "
                    + "OptimisticLockException fırlatılır.";
        }
        if (lower.contains(" for update")) {
            return "SELECT ... FOR UPDATE: pessimistic write lock; satır commit/rollback'e kadar kilitli.";
        }
        return null;
    }

    private static String rootMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root != null && root.getCause() != null) {
            root = root.getCause();
        }
        return root == null ? "unknown" : root.getMessage();
    }
}
