package com.javadeeplab.security.permissionmatrix.service.impl;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Calculation;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Matrix;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Row;
import com.javadeeplab.security.permissionmatrix.model.PermissionMatrixExperiment;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixLabServiceImpl.Observation;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixReader.CatalogSnapshot;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixReader.RoleRow;
import com.javadeeplab.security.permissionmatrix.service.impl.PreAuthorizeEndpointScanner.ProtectedEndpoint;

/**
 * Measures the three permission-matrix experiments from the real database tables and the real controller mappings.
 * Expected values are the constants measured on the seeded data; every value in the matrix is computed at runtime.
 */
final class PermissionMatrixExperimentRunner implements PermissionMatrixLabServiceImpl.ExperimentRunner {
    private static final String TITLE_ROLE_PERMISSIONS = "role × permission from role_permission";
    private static final String TITLE_ENDPOINT_ACCESS = "role × @PreAuthorize endpoint";
    private static final String TITLE_ROLE_VS_AUTHORITY = "role × SpEL authority expression";

    private static final int EXPECTED_ROLE_COUNT = 8;
    private static final int EXPECTED_PERMISSION_COUNT = 14;
    private static final int EXPECTED_LINK_COUNT = 47;
    private static final int EXPECTED_PREAUTHORIZE_ENDPOINTS = 9;
    private static final Map<String, Integer> EXPECTED_PERMISSION_COUNTS = Map.of(
            "ADMIN", 13,
            "AUDITOR", 5,
            "CUSTOMER", 3,
            "EMPLOYEE", 2,
            "GUEST", 1,
            "MANAGER", 6,
            "SUPPORT", 3,
            "SUPER_ADMIN", 14);

    private static final String PRIMARY_ROLE = "ADMIN";
    private static final String PRODUCT_DELETE_ENDPOINT = "DELETE /api/v1/products/{id}";
    private static final String PRODUCT_GET_ENDPOINT = "GET /api/v1/products/{id}";
    private static final String RESET_ENDPOINT = "POST /api/v1/laboratories/{id}/reset";

    private static final String HAS_ROLE_ADMIN = "hasRole('ADMIN')";
    private static final String HAS_AUTHORITY_ROLE_ADMIN = "hasAuthority('ROLE_ADMIN')";
    private static final String HAS_AUTHORITY_ADMIN = "hasAuthority('ADMIN')";
    private static final String HAS_AUTHORITY_PRODUCT_DELETE = "hasAuthority('PRODUCT_DELETE')";
    private static final List<String> ROLE_VS_AUTHORITY_EXPRESSIONS =
            List.of(HAS_ROLE_ADMIN, HAS_AUTHORITY_ROLE_ADMIN, HAS_AUTHORITY_ADMIN, HAS_AUTHORITY_PRODUCT_DELETE);

    /** The prefix JwtConfig's JwtAuthenticationConverter adds to every role claim. */
    private static final String ROLE_PREFIX = "ROLE_";

    private static final Method FALLBACK_HANDLER_METHOD = fallbackHandlerMethod();

    private final PermissionMatrixReader reader;
    private final PreAuthorizeEndpointScanner scanner;
    private final PreAuthorizeEvaluator evaluator;

    PermissionMatrixExperimentRunner(DataSource dataSource, RequestMappingHandlerMapping handlerMapping) {
        this.reader = new PermissionMatrixReader(dataSource);
        this.scanner = new PreAuthorizeEndpointScanner(handlerMapping);
        this.evaluator = new PreAuthorizeEvaluator();
    }

    @Override
    public Observation run(PermissionMatrixExperiment experiment) {
        CatalogSnapshot before = reader.read();
        Evaluated evaluated = switch (experiment) {
            case ROLE_PERMISSIONS -> rolePermissions(before);
            case ENDPOINT_ACCESS -> endpointAccess(before);
            case ROLE_VS_AUTHORITY -> roleVsAuthority(before);
        };
        CatalogSnapshot after = reader.read();
        return new Observation(evaluated.matrix(), evaluated.calculations(), after.rowsChangedSince(before));
    }

    private Evaluated rolePermissions(CatalogSnapshot snapshot) {
        List<String> columns = snapshot.permissionCodes();
        List<Row> rows = snapshot.roles().stream()
                .map(role -> {
                    Set<Long> granted = snapshot.linksByRole().getOrDefault(role.id(), Set.of());
                    List<Boolean> cells = snapshot.permissions().stream()
                            .map(permission -> granted.contains(permission.id()))
                            .toList();
                    return new Row(role.code(), cells);
                })
                .toList();
        Matrix matrix = new Matrix(TITLE_ROLE_PERMISSIONS, "Role", columns, rows);

        List<Calculation> calculations = new ArrayList<>();
        calculations.add(integer("roles in the role table", snapshot.roleCount(), EXPECTED_ROLE_COUNT));
        calculations.add(
                integer("permissions in the permission table", snapshot.permissionCount(), EXPECTED_PERMISSION_COUNT));
        calculations.add(integer("role_permission links", snapshot.linkCount(), EXPECTED_LINK_COUNT));
        for (RoleRow role : snapshot.roles()) {
            calculations.add(integer(
                    role.code() + " permission count",
                    snapshot.permissionCountFor(role.id()),
                    EXPECTED_PERMISSION_COUNTS.getOrDefault(role.code(), -1)));
        }
        calculations.add(cellFact(matrix, "ADMIN", "PRODUCT_DELETE", true));
        calculations.add(cellFact(matrix, "MANAGER", "PRODUCT_DELETE", false));
        calculations.add(cellFact(matrix, "ADMIN", "AUDIT_VIEW", false));
        calculations.add(cellFact(matrix, "GUEST", "PRODUCT_DELETE", false));
        calculations.add(cellFact(matrix, "GUEST", "PRODUCT_READ", true));
        return new Evaluated(matrix, List.copyOf(calculations));
    }

    private Evaluated endpointAccess(CatalogSnapshot snapshot) {
        List<ProtectedEndpoint> endpoints = scanner.scan();
        List<String> columns = endpoints.stream().map(ProtectedEndpoint::column).toList();
        List<Row> rows = snapshot.roles().stream()
                .map(role -> {
                    Authentication authentication = authentication(role.code(), snapshot.permissionCodesFor(role.id()));
                    List<Boolean> cells = endpoints.stream()
                            .map(endpoint -> evaluator.grants(
                                    endpoint.expression(), authentication, endpoint.target(), endpoint.method()))
                            .toList();
                    return new Row(role.code(), cells);
                })
                .toList();
        Matrix matrix = new Matrix(TITLE_ENDPOINT_ACCESS, "Role", columns, rows);

        String lowestRole = lowestRole(snapshot, null);
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(integer("@PreAuthorize endpoints", endpoints.size(), EXPECTED_PREAUTHORIZE_ENDPOINTS));
        calculations.add(cellFact(matrix, "ADMIN", PRODUCT_DELETE_ENDPOINT, true));
        calculations.add(cellFact(matrix, "MANAGER", PRODUCT_DELETE_ENDPOINT, false));
        calculations.add(cellFact(matrix, lowestRole, PRODUCT_DELETE_ENDPOINT, false));
        calculations.add(cellFact(matrix, "GUEST", PRODUCT_GET_ENDPOINT, true));
        calculations.add(cellFact(matrix, "ADMIN", RESET_ENDPOINT, true));
        calculations.add(cellFact(matrix, "MANAGER", RESET_ENDPOINT, true));
        calculations.add(cellFact(matrix, "GUEST", RESET_ENDPOINT, false));
        calculations.add(cellFact(matrix, "SUPER_ADMIN", PRODUCT_DELETE_ENDPOINT, true));
        return new Evaluated(matrix, List.copyOf(calculations));
    }

    private Evaluated roleVsAuthority(CatalogSnapshot snapshot) {
        List<String> roleCodes = snapshot.roles().stream().map(RoleRow::code).toList();
        String firstRole =
                roleCodes.contains(PRIMARY_ROLE) ? PRIMARY_ROLE : roleCodes.isEmpty() ? "none" : roleCodes.getFirst();
        String secondRole = lowestRole(snapshot, firstRole);
        List<String> rowLabels = firstRole.equals(secondRole) ? List.of(firstRole) : List.of(firstRole, secondRole);

        List<ProtectedEndpoint> endpoints = scanner.scan();
        ProtectedEndpoint handler = endpoints.isEmpty() ? null : endpoints.getFirst();
        List<Row> rows = new ArrayList<>();
        for (String code : rowLabels) {
            Set<String> permissions = snapshot.roles().stream()
                    .filter(role -> role.code().equals(code))
                    .findFirst()
                    .map(role -> snapshot.permissionCodesFor(role.id()))
                    .orElse(Set.of());
            Authentication authentication = authentication(code, permissions);
            List<Boolean> cells = ROLE_VS_AUTHORITY_EXPRESSIONS.stream()
                    .map(expression -> evaluate(expression, authentication, handler))
                    .toList();
            rows.add(new Row(code, cells));
        }
        Matrix matrix = new Matrix(TITLE_ROLE_VS_AUTHORITY, "Role", ROLE_VS_AUTHORITY_EXPRESSIONS, rows);

        List<Calculation> calculations = new ArrayList<>();
        calculations.add(integer("roles evaluated", rowLabels.size(), 2));
        if (rowLabels.size() >= 1) {
            String first = rowLabels.getFirst();
            calculations.add(cellFact(matrix, first, HAS_ROLE_ADMIN, true));
            calculations.add(cellFact(matrix, first, HAS_AUTHORITY_ROLE_ADMIN, true));
            calculations.add(cellFact(matrix, first, HAS_AUTHORITY_ADMIN, false));
            calculations.add(cellFact(matrix, first, HAS_AUTHORITY_PRODUCT_DELETE, true));
        }
        if (rowLabels.size() >= 2) {
            String second = rowLabels.get(1);
            calculations.add(cellFact(matrix, second, HAS_ROLE_ADMIN, false));
            calculations.add(cellFact(matrix, second, HAS_AUTHORITY_ROLE_ADMIN, false));
            calculations.add(cellFact(matrix, second, HAS_AUTHORITY_ADMIN, false));
            calculations.add(cellFact(matrix, second, HAS_AUTHORITY_PRODUCT_DELETE, false));
        }
        boolean sameResult = rows.stream().allMatch(row -> column(row, 0) == column(row, 1));
        boolean noAdminAuthority = rows.stream().allMatch(row -> !column(row, 2));
        calculations.add(bool("hasRole('ADMIN') equals hasAuthority('ROLE_ADMIN') for every role", sameResult, true));
        calculations.add(bool("hasAuthority('ADMIN') false for every role", noAdminAuthority, true));
        return new Evaluated(matrix, List.copyOf(calculations));
    }

    private boolean evaluate(String expression, Authentication authentication, ProtectedEndpoint handler) {
        if (handler != null) {
            return evaluator.grants(expression, authentication, handler.target(), handler.method());
        }
        return evaluator.grants(expression, authentication, this, FALLBACK_HANDLER_METHOD);
    }

    /**
     * Mirrors JwtConfig's JwtAuthenticationConverter: each role becomes {@code ROLE_<code>} and each permission
     * becomes a plain authority.
     */
    private static Authentication authentication(String roleCode, Set<String> permissionCodes) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + roleCode));
        permissionCodes.stream()
                .sorted()
                .forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission)));
        return UsernamePasswordAuthenticationToken.authenticated("role:" + roleCode, null, authorities);
    }

    private static String lowestRole(CatalogSnapshot snapshot, String excludedCode) {
        return snapshot.roles().stream()
                .filter(role -> excludedCode == null || !role.code().equals(excludedCode))
                .min(Comparator.comparingInt((RoleRow role) -> snapshot.permissionCountFor(role.id()))
                        .thenComparing(RoleRow::code))
                .map(RoleRow::code)
                .orElse(excludedCode == null ? "none" : excludedCode);
    }

    private static Calculation cellFact(Matrix matrix, String rowLabel, String columnLabel, boolean expected) {
        Boolean actual = cell(matrix, rowLabel, columnLabel);
        String value = actual == null ? "missing" : actual.toString();
        boolean exact = actual != null && actual == expected;
        return new Calculation(rowLabel + " × " + columnLabel, "Boolean", value, Boolean.toString(expected), exact);
    }

    private static Boolean cell(Matrix matrix, String rowLabel, String columnLabel) {
        int column = matrix.columns().indexOf(columnLabel);
        if (column < 0) {
            return null;
        }
        return matrix.rows().stream()
                .filter(row -> row.label().equals(rowLabel))
                .map(row -> row.cells().get(column))
                .findFirst()
                .orElse(null);
    }

    private static boolean column(Row row, int index) {
        return index < row.cells().size() && Boolean.TRUE.equals(row.cells().get(index));
    }

    private static Calculation integer(String expression, int value, int expected) {
        return new Calculation(
                expression, "Integer", Integer.toString(value), Integer.toString(expected), value == expected);
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        return new Calculation(
                expression, "Boolean", Boolean.toString(value), Boolean.toString(expected), value == expected);
    }

    private static Method fallbackHandlerMethod() {
        try {
            return PermissionMatrixExperimentRunner.class.getDeclaredMethod("fallbackHandler");
        } catch (NoSuchMethodException failure) {
            throw new IllegalStateException("Fallback handler method is missing", failure);
        }
    }

    private void fallbackHandler() {
        // Only a Method handle for the security expression root when no @PreAuthorize endpoint exists; never called.
    }

    private record Evaluated(Matrix matrix, List<Calculation> calculations) {}
}
