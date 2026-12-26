package com.javadeeplab.security.ratelimit.dto;

import java.util.List;

/** Expected and observed decisions from one in-memory experiment. */
public record RateLimitLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
