package com.javadeeplab.security.useradmin.dto;

import java.util.List;

public record UserAdminLabResult(
        String experiment, Matrix before, Matrix after, List<Audit> decisions, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Audit(String actor, String action, String target, String role, String decision, String reason) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
