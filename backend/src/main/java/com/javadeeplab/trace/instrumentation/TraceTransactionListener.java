package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Spring Framework 6.1+ {@link TransactionExecutionListener}: called by the PlatformTransactionManager itself, so
 * begin/commit/rollback here are real, not inferred from annotations. Spring Boot registers every listener bean
 * on the auto-configured transaction manager.
 */
@Component
public class TraceTransactionListener implements TransactionExecutionListener {

    private final TraceRecorder recorder;

    public TraceTransactionListener(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void afterBegin(TransactionExecution transaction, Throwable beginFailure) {
        TraceContext context = TraceContextHolder.current().orElse(null);
        if (context == null || !recorder.isActive()) {
            return;
        }
        String txId = context.beginTransaction();
        recorder.record(TraceRecorder.event(
                        EventType.TX_BEGIN,
                        Layer.TRANSACTION,
                        "BEGIN " + txId + (transaction.isReadOnly() ? " (read-only)" : ""))
                .status(beginFailure == null ? TraceStatus.STARTED : TraceStatus.FAILED)
                .transactionId(txId)
                .transactionStatus("ACTIVE")
                .className("org.springframework.orm.jpa.JpaTransactionManager")
                .methodName("doBegin")
                .data(describe(transaction))
                .explanation(TraceText.get("tx.begin"))
                .educationalNote(
                        transaction.isReadOnly()
                                ? TraceText.get("tx.beginNote.yes")
                                : TraceText.get("tx.beginNote.no", transaction.getTransactionName())));
    }

    @Override
    public void beforeCommit(TransactionExecution transaction) {
        TraceContext context = TraceContextHolder.current().orElse(null);
        if (context == null || !recorder.isActive()) {
            return;
        }
        recorder.record(TraceRecorder.event(
                        EventType.TX_COMMIT, Layer.TRANSACTION, "COMMIT requested " + context.currentTransactionId())
                .status(TraceStatus.STARTED)
                .transactionStatus("COMMITTING")
                .className("org.springframework.orm.jpa.JpaTransactionManager")
                .methodName("doCommit")
                .data(describe(transaction))
                .explanation(TraceText.get("tx.beforeCommit"))
                .educationalNote(TraceText.get("tx.writeBehind")));
    }

    @Override
    public void afterCommit(TransactionExecution transaction, Throwable commitFailure) {
        TraceContext context = TraceContextHolder.current().orElse(null);
        if (context == null || !recorder.isActive()) {
            return;
        }
        String txId = context.endTransaction();
        boolean ok = commitFailure == null;
        recorder.record(TraceRecorder.event(
                        EventType.TX_COMMIT, Layer.TRANSACTION, (ok ? "COMMITTED " : "COMMIT FAILED ") + txId)
                .status(ok ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                .transactionId(txId)
                .transactionStatus(ok ? "COMMITTED" : "FAILED")
                .className("org.springframework.orm.jpa.JpaTransactionManager")
                .methodName("doCommit")
                .outputSummary(ok ? null : commitFailure.getClass().getName() + ": " + commitFailure.getMessage())
                .explanation(ok ? TraceText.get("tx.commit.yes") : TraceText.get("tx.commit.no")));
    }

    @Override
    public void afterRollback(TransactionExecution transaction, Throwable rollbackFailure) {
        TraceContext context = TraceContextHolder.current().orElse(null);
        if (context == null || !recorder.isActive()) {
            return;
        }
        String txId = context.endTransaction();
        recorder.record(TraceRecorder.event(EventType.TX_ROLLBACK, Layer.TRANSACTION, "ROLLBACK " + txId)
                .status(TraceStatus.FAILED)
                .transactionId(txId)
                .transactionStatus("ROLLED_BACK")
                .className("org.springframework.orm.jpa.JpaTransactionManager")
                .methodName("doRollback")
                .data(describe(transaction))
                .explanation(TraceText.get("tx.rollback"))
                .educationalNote(TraceText.get("tx.rollbackNote")));
    }

    private static Map<String, Object> describe(TransactionExecution transaction) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", transaction.getTransactionName());
        data.put("newTransaction", transaction.isNewTransaction());
        data.put("nested", transaction.isNested());
        data.put("readOnly", transaction.isReadOnly());
        data.put("rollbackOnly", transaction.isRollbackOnly());
        return data;
    }
}
