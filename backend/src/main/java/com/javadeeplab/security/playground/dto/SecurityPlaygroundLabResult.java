package com.javadeeplab.security.playground.dto;

import java.util.List;

/** Expected and observed decisions from one in-memory experiment. */
public record SecurityPlaygroundLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
