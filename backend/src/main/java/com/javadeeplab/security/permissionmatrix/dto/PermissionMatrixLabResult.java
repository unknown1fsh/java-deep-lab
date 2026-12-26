package com.javadeeplab.security.permissionmatrix.dto;

import java.util.List;

/**
 * One permission-matrix experiment: the observed matrix serialized into {@code data.matrix} and the facts checked in
 * {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param matrix the observed role × permission, role × endpoint or role × expression matrix
 * @param calculations the facts checked against the observed matrix
 */
public record PermissionMatrixLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {

    /**
     * One observed boolean matrix, serialized into {@code data.matrix}.
     *
     * @param title what the two axes compare
     * @param rowHeader the meaning of a row label, e.g. {@code Role}
     * @param columns the column labels, already sorted
     * @param rows the rows; every row has exactly one cell per column
     */
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {
        public Matrix {
            List<String> columnCopy = List.copyOf(columns);
            List<Row> rowCopy = List.copyOf(rows);
            if (rowCopy.stream().anyMatch(row -> row.cells().size() != columnCopy.size())) {
                throw new IllegalArgumentException("Every matrix row must have one cell per column");
            }
            columns = columnCopy;
            rows = rowCopy;
        }
    }

    /**
     * One matrix row.
     *
     * @param label the row label, e.g. a role code
     * @param cells the boolean cells in the same order as {@link Matrix#columns()}
     */
    public record Row(String label, List<Boolean> cells) {
        public Row {
            cells = List.copyOf(cells);
        }
    }

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed in the matrix
     * @param type the value's type: {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
