package com.javadeeplab.security.unsafe.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;

/**
 * Runs every statement in a read-only transaction that is always rolled back, so even the injected
 * query cannot change data. The lab tables hold only fake seed rows.
 */
final class UnsafeLabStore {
    private final DataSource dataSource;

    UnsafeLabStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    <T> T readOnly(Work<T> work) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.createStatement()) {
                    statement.execute("SET TRANSACTION READ ONLY");
                    statement.execute("SET LOCAL statement_timeout = '2s'");
                }
                return work.run(connection);
            } finally {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
        }
    }

    /** Deliberately vulnerable: the input becomes part of the SQL text. */
    static int countByConcatenatedUsername(Connection connection, String input) throws SQLException {
        String sql = unsafeSql(input);
        try (var statement = connection.createStatement();
                var rows = statement.executeQuery(sql)) {
            return count(rows);
        }
    }

    static String unsafeSql(String input) {
        return "SELECT username FROM lab_sec_unsafe_customer WHERE username = '" + input + "'";
    }

    static int countByBoundUsername(Connection connection, String input) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT username FROM lab_sec_unsafe_customer WHERE username = ?")) {
            statement.setString(1, input);
            try (var rows = statement.executeQuery()) {
                return count(rows);
            }
        }
    }

    static long orderIdOf(Connection connection, String owner) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT id FROM lab_sec_unsafe_order WHERE owner = ?")) {
            statement.setString(1, owner);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalStateException("Seed order missing for " + owner);
                }
                return rows.getLong(1);
            }
        }
    }

    /** Deliberately vulnerable: the id alone decides access. */
    static int countOrderById(Connection connection, long id) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT item FROM lab_sec_unsafe_order WHERE id = ?")) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) {
                return count(rows);
            }
        }
    }

    static int countOrderByIdAndOwner(Connection connection, long id, String owner) throws SQLException {
        try (var statement =
                connection.prepareStatement("SELECT item FROM lab_sec_unsafe_order WHERE id = ? AND owner = ?")) {
            statement.setLong(1, id);
            statement.setString(2, owner);
            try (var rows = statement.executeQuery()) {
                return count(rows);
            }
        }
    }

    static int countCustomers(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
                var rows = statement.executeQuery("SELECT count(*) FROM lab_sec_unsafe_customer")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static int count(ResultSet rows) throws SQLException {
        int count = 0;
        while (rows.next()) {
            count++;
        }
        return count;
    }

    @FunctionalInterface
    interface Work<T> {
        T run(Connection connection) throws SQLException;
    }
}
