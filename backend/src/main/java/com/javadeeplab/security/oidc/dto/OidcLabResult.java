package com.javadeeplab.security.oidc.dto;

import java.util.List;

/** The observations from one local OAuth2 or OpenID Connect experiment. */
public record OidcLabResult(String experiment, Matrix matrix, List<Calculation> calculations) {
    public record Matrix(String title, String rowHeader, List<String> columns, List<Row> rows) {}

    public record Row(String label, List<Boolean> cells) {}

    public record Calculation(String expression, String type, String value, String expected, boolean exact) {}
}
