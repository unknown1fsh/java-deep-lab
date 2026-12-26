package com.javadeeplab.security.unsafe.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.javadeeplab.integration.support.IntegrationDatabase;

/** The protection the lab text claims: every statement runs read-only and nothing survives the call. */
@SpringBootTest
@ActiveProfiles({"education", "test"})
@Timeout(30)
class UnsafeLabStoreIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private DataSource dataSource;

    @Test
    void theTransactionIsReadOnly() throws SQLException {
        var store = new UnsafeLabStore(dataSource);
        String readOnly = store.readOnly(connection -> {
            try (var statement = connection.createStatement();
                    var rows = statement.executeQuery("SHOW transaction_read_only")) {
                rows.next();
                return rows.getString(1);
            }
        });
        assertThat(readOnly).isEqualTo("on");
    }

    @Test
    void aWriteIsRejectedAndTheTableIsUnchanged() throws SQLException {
        var store = new UnsafeLabStore(dataSource);
        assertThatThrownBy(() -> store.readOnly(connection -> {
                    try (var statement = connection.createStatement()) {
                        return statement.executeUpdate("UPDATE lab_sec_unsafe_customer SET secret_note = 'changed'");
                    }
                }))
                .isInstanceOf(SQLException.class)
                .extracting(failure -> ((SQLException) failure).getSQLState())
                .isEqualTo("25006");
        int customers = store.readOnly(UnsafeLabStore::countCustomers);
        assertThat(customers).isEqualTo(UnsafeExperimentRunner.SEEDED_CUSTOMERS);
        String note = store.readOnly(connection -> {
            try (var statement = connection.createStatement();
                    var rows = statement.executeQuery(
                            "SELECT count(*) FROM lab_sec_unsafe_customer WHERE secret_note = 'changed'")) {
                rows.next();
                return rows.getString(1);
            }
        });
        assertThat(note).isEqualTo("0");
    }
}
