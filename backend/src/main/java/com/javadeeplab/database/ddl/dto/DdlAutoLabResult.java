package com.javadeeplab.database.ddl.dto;

import java.util.List;

/**
 * What one ddl-auto experiment observed against Hibernate 7 schema tooling and PostgreSQL on the read-only V14 table
 * {@code lab_ddl_customer}, checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the script, SQLSTATE and columns the experiment really observed
 */
public record DdlAutoLabResult(String experiment, List<Calculation> calculations) {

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
