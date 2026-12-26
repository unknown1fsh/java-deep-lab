package com.javadeeplab.security.unsafe.dto;

import java.util.List;

/** The unsafe and safe version of one vulnerability, side by side. */
public record UnsafeLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
