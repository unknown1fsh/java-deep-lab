package com.javadeeplab.background.scheduling.dto;

import java.util.List;

/** Expected and observed decisions from one scheduling experiment. */
public record SchedulingLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
