package com.javadeeplab.security.permissionmatrix.service.impl;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;

/**
 * Lab-owned read-only access to the identity reference tables. Only role codes, permission codes and the
 * role_permission links are read; users, e-mail addresses and password hashes are never queried. Each snapshot runs
 * in a read-only transaction that is always rolled back, so the lab cannot change a row.
 */
final class PermissionMatrixReader {
    private final DataSource dataSource;

    PermissionMatrixReader(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    CatalogSnapshot read() {
        try (var connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            boolean originalReadOnly = connection.isReadOnly();
            connection.setAutoCommit(false);
            connection.setReadOnly(true);
            try {
                CatalogSnapshot snapshot =
                        new CatalogSnapshot(readRoles(connection), readPermissions(connection), readLinks(connection));
                connection.rollback();
                return snapshot;
            } finally {
                try {
                    connection.rollback();
                } finally {
                    connection.setReadOnly(originalReadOnly);
                    connection.setAutoCommit(originalAutoCommit);
                }
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Permission matrix JDBC read failed", failure);
        }
    }

    private static List<RoleRow> readRoles(Connection connection) throws SQLException {
        List<RoleRow> rows = new ArrayList<>();
        try (var statement = connection.prepareStatement("SELECT id, code FROM role ORDER BY code");
                var result = statement.executeQuery()) {
            while (result.next()) {
                rows.add(new RoleRow(result.getLong("id"), result.getString("code")));
            }
        }
        return rows;
    }

    private static List<PermissionRow> readPermissions(Connection connection) throws SQLException {
        List<PermissionRow> rows = new ArrayList<>();
        try (var statement = connection.prepareStatement("SELECT id, code FROM permission ORDER BY code");
                var result = statement.executeQuery()) {
            while (result.next()) {
                rows.add(new PermissionRow(result.getLong("id"), result.getString("code")));
            }
        }
        return rows;
    }

    private static Map<Long, Set<Long>> readLinks(Connection connection) throws SQLException {
        Map<Long, Set<Long>> links = new LinkedHashMap<>();
        try (var statement = connection.prepareStatement("SELECT role_id, permission_id FROM role_permission");
                var result = statement.executeQuery()) {
            while (result.next()) {
                links.computeIfAbsent(result.getLong("role_id"), id -> new LinkedHashSet<>())
                        .add(result.getLong("permission_id"));
            }
        }
        return links;
    }

    record RoleRow(long id, String code) {}

    record PermissionRow(long id, String code) {}

    record CatalogSnapshot(List<RoleRow> roles, List<PermissionRow> permissions, Map<Long, Set<Long>> linksByRole) {
        CatalogSnapshot {
            roles = List.copyOf(roles);
            permissions = List.copyOf(permissions);
            Map<Long, Set<Long>> copy = new LinkedHashMap<>();
            linksByRole.forEach((roleId, permissionIds) -> copy.put(roleId, Set.copyOf(permissionIds)));
            linksByRole = Collections.unmodifiableMap(copy);
        }

        int roleCount() {
            return roles.size();
        }

        int permissionCount() {
            return permissions.size();
        }

        int linkCount() {
            return linksByRole.values().stream().mapToInt(Set::size).sum();
        }

        List<String> permissionCodes() {
            return permissions.stream().map(PermissionRow::code).toList();
        }

        Set<String> permissionCodesFor(long roleId) {
            Set<Long> granted = linksByRole.getOrDefault(roleId, Set.of());
            Set<String> codes = new LinkedHashSet<>();
            for (PermissionRow permission : permissions) {
                if (granted.contains(permission.id())) {
                    codes.add(permission.code());
                }
            }
            return codes;
        }

        int permissionCountFor(long roleId) {
            return permissionCodesFor(roleId).size();
        }

        /** Sum of the row-count differences of the three read-only tables between two snapshots. */
        int rowsChangedSince(CatalogSnapshot earlier) {
            return Math.abs(roleCount() - earlier.roleCount())
                    + Math.abs(permissionCount() - earlier.permissionCount())
                    + Math.abs(linkCount() - earlier.linkCount());
        }
    }
}
