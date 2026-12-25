package com.javadeeplab.database.ddl.service.impl;

import java.util.List;

/**
 * Reads the real column names of a table from {@code information_schema.columns} in the default schema, so the lab can
 * prove after every request that the V14 table {@code lab_ddl_customer} still has exactly {@code id} and {@code name}.
 */
interface SchemaColumnsReader {

    /** Column names of {@code table} in {@code current_schema()}, in ordinal position order. */
    List<String> columnsOf(String table);
}
