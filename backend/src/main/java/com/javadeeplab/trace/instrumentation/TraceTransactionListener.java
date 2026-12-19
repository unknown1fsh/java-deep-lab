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
                .explanation("JpaTransactionManager yeni bir transaction başlattı: Hikari'den bağlantı alındı, "
                        + "autoCommit=false yapıldı, EntityManager transaction'a bağlandı.")
                .educationalNote(
                        transaction.isReadOnly()
                                ? "readOnly=true: Hibernate FlushMode.MANUAL kullanır, dirty checking snapshot'ı tutmaz; "
                                        + "JDBC bağlantısı da read-only işaretlenir."
                                : "Transaction adı genelde 'SınıfAdı.methodAdı' olur: "
                                        + transaction.getTransactionName()));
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
                .explanation("Commit başlıyor. Hibernate önce FLUSH yapar: persistence context'teki değişiklikler "
                        + "(dirty checking) burada SQL'e dönüşür.")
                .educationalNote("Write-behind: save()/setter çağrıldığı anda değil, flush anında SQL gider. "
                        + "Aşağıdaki UPDATE/DELETE'lerin bu adımdan SONRA geldiğine dikkat."));
    }

    @Override
    public void afterCommit(TransactionExecution transaction, Throwable commitFailure) {
        TraceContext context = TraceContextHolder.current().orElse(null);
        if (context == null || !recorder.isActive()) {
            return;
        }
        String txId = context.endTransaction();
        boolean ok = commitFailure == null;
        recorder.record(
                TraceRecorder.event(
                                EventType.TX_COMMIT, Layer.TRANSACTION, (ok ? "COMMITTED " : "COMMIT FAILED ") + txId)
                        .status(ok ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                        .transactionId(txId)
                        .transactionStatus(ok ? "COMMITTED" : "FAILED")
                        .className("org.springframework.orm.jpa.JpaTransactionManager")
                        .methodName("doCommit")
                        .outputSummary(
                                ok ? null : commitFailure.getClass().getName() + ": " + commitFailure.getMessage())
                        .explanation(
                                ok
                                        ? "Transaction commit edildi; değişiklikler artık kalıcı ve diğer transaction'lara görünür."
                                        : "Commit sırasında hata oluştu (ör. flush'ta constraint ya da optimistic lock ihlali)."));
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
                .explanation("Transaction geri alındı: bu transaction içinde yapılan tüm değişiklikler iptal edildi.")
                .educationalNote("Varsayılan kural: RuntimeException ve Error → rollback; checked exception → commit "
                        + "(rollbackFor ile değiştirilebilir)."));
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
