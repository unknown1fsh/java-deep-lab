package com.javadeeplab.database.osiv.dto;

import java.util.List;

/**
 * What one open-in-view experiment observed against PostgreSQL on the reused JPA-02 tables {@code lab_n1_order} and
 * {@code lab_n1_order_line}: the SQL statements of the service and view phases, the outcome of the view step and
 * whether an EntityManager stayed bound, checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the SQL, rows and transaction state the experiment really observed
 */
public record OpenInViewLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed during the experiment
     * @param type the value's type: {@code String}, {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
