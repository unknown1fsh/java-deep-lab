package com.javadeeplab.security.useradmin.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Audit;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Matrix;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Row;
import com.javadeeplab.security.useradmin.service.impl.RoleAdminService.Decision;

final class RoleAdminStore {
    private final Connection connection;

    RoleAdminStore(Connection connection) {
        this.connection = connection;
    }

    int highestRank(UUID runId, String username) throws SQLException {
        return query(
                """
                SELECT COALESCE(MAX(r.rank), 0)
                FROM lab_sec_user u
                JOIN lab_sec_user_role ur ON ur.user_id = u.id
                JOIN lab_sec_role r ON r.code = ur.role_code
                WHERE u.run_id = ? AND u.username = ?
                """,
                rows -> {
                    rows.next();
                    return rows.getInt(1);
                },
                runId,
                username);
    }

    int rank(String role) throws SQLException {
        return query(
                "SELECT rank FROM lab_sec_role WHERE code = ?",
                rows -> {
                    if (!rows.next()) {
                        throw new IllegalArgumentException("Unknown lab role: " + role);
                    }
                    return rows.getInt(1);
                },
                role);
    }

    List<String> lockAdmins(UUID runId) throws SQLException {
        return query(
                """
                SELECT u.username
                FROM lab_sec_user u
                JOIN lab_sec_user_role ur ON ur.user_id = u.id
                WHERE u.run_id = ? AND ur.role_code = 'ADMIN'
                ORDER BY u.username
                FOR UPDATE OF ur
                """,
                rows -> {
                    var admins = new ArrayList<String>();
                    while (rows.next()) {
                        admins.add(rows.getString(1));
                    }
                    return admins;
                },
                runId);
    }

    void grant(UUID runId, String target, String role) throws SQLException {
        update("""
                INSERT INTO lab_sec_user_role (user_id, role_code)
                SELECT id, ? FROM lab_sec_user WHERE run_id = ? AND username = ?
                ON CONFLICT DO NOTHING
                """, role, runId, target);
    }

    void revoke(UUID runId, String target, String role) throws SQLException {
        update("""
                DELETE FROM lab_sec_user_role ur USING lab_sec_user u
                WHERE ur.user_id = u.id AND ur.role_code = ? AND u.run_id = ? AND u.username = ?
                """, role, runId, target);
    }

    void audit(UUID runId, String actor, String action, String target, String role, Decision decision)
            throws SQLException {
        update(
                """
                INSERT INTO lab_sec_audit (run_id, actor, action, target, role_code, decision, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                runId,
                actor,
                action,
                target,
                role,
                decision.status().name(),
                decision.reason().name());
    }

    void seedUser(UUID runId, String username, String role) throws SQLException {
        update("INSERT INTO lab_sec_user (id, run_id, username) VALUES (?, ?, ?)", UUID.randomUUID(), runId, username);
        if (role != null) {
            grant(runId, username, role);
        }
    }

    Matrix matrix(UUID runId, String title, String rowHeader) throws SQLException {
        return query(
                """
                SELECT u.username, r.code, ur.user_id IS NOT NULL
                FROM lab_sec_user u CROSS JOIN lab_sec_role r
                LEFT JOIN lab_sec_user_role ur ON ur.user_id = u.id AND ur.role_code = r.code
                WHERE u.run_id = ?
                ORDER BY u.username, r.rank DESC, r.code
                """,
                rows -> {
                    var columns = new LinkedHashSet<String>();
                    var users = new LinkedHashMap<String, List<Boolean>>();
                    while (rows.next()) {
                        columns.add(rows.getString(2));
                        users.computeIfAbsent(rows.getString(1), username -> new ArrayList<>())
                                .add(rows.getBoolean(3));
                    }
                    var matrixRows = users.entrySet().stream()
                            .map(user -> new Row(user.getKey(), List.copyOf(user.getValue())))
                            .toList();
                    return new Matrix(title, rowHeader, List.copyOf(columns), matrixRows);
                },
                runId);
    }

    List<Audit> audits(UUID runId) throws SQLException {
        return query(
                """
                SELECT actor, action, target, role_code, decision, reason FROM lab_sec_audit
                WHERE run_id = ? ORDER BY id
                """,
                rows -> {
                    var audits = new ArrayList<Audit>();
                    while (rows.next()) {
                        audits.add(new Audit(
                                rows.getString(1),
                                rows.getString(2),
                                rows.getString(3),
                                rows.getString(4),
                                rows.getString(5),
                                rows.getString(6)));
                    }
                    return List.copyOf(audits);
                },
                runId);
    }

    void cleanup(UUID runId) throws SQLException {
        update("DELETE FROM lab_sec_audit WHERE run_id = ?", runId);
        update("DELETE FROM lab_sec_user WHERE run_id = ?", runId);
    }

    int rowsLeft(UUID runId) throws SQLException {
        return query(
                """
                SELECT (SELECT count(*) FROM lab_sec_user WHERE run_id = ?)
                     + (SELECT count(*) FROM lab_sec_audit WHERE run_id = ?)
                """,
                rows -> {
                    rows.next();
                    return rows.getInt(1);
                },
                runId,
                runId);
    }

    private void update(String sql, Object... parameters) throws SQLException {
        try (var statement = prepare(sql, parameters)) {
            statement.executeUpdate();
        }
    }

    private <T> T query(String sql, RowReader<T> reader, Object... parameters) throws SQLException {
        try (var statement = prepare(sql, parameters);
                var rows = statement.executeQuery()) {
            return reader.read(rows);
        }
    }

    private PreparedStatement prepare(String sql, Object[] parameters) throws SQLException {
        var statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            return statement;
        } catch (SQLException | RuntimeException failure) {
            try {
                statement.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    @FunctionalInterface
    private interface RowReader<T> {
        T read(ResultSet rows) throws SQLException;
    }
}
