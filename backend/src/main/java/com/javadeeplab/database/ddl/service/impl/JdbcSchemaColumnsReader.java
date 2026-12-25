package com.javadeeplab.database.ddl.service.impl;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Queries PostgreSQL's {@code information_schema.columns}; one SELECT per lab request, never a cached answer. */
@Component("ddlAutoSchemaColumnsReader")
class JdbcSchemaColumnsReader implements SchemaColumnsReader {

    static final String COLUMNS_SQL = "SELECT column_name FROM information_schema.columns"
            + " WHERE table_schema = current_schema() AND table_name = ? ORDER BY ordinal_position";

    private final JdbcTemplate jdbcTemplate;

    JdbcSchemaColumnsReader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<String> columnsOf(String table) {
        return List.copyOf(jdbcTemplate.queryForList(COLUMNS_SQL, String.class, table));
    }
}
