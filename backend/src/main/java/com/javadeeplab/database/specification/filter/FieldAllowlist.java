package com.javadeeplab.database.specification.filter;

import java.util.List;
import java.util.Map;

/**
 * The public filter fields of the lab product and the entity path each one maps to. Any other field, for example the
 * internal {@code internalCost} column, is rejected with {@link RejectedFieldException} before a Specification is
 * built and before any SQL runs.
 */
public final class FieldAllowlist {

    private static final Map<String, String> FIELDS = Map.of(
            "name", "name",
            "category", "category",
            "price", "price",
            "stock", "stock");

    /** Resolves an allowlisted public field name to its entity path, or rejects it. */
    public String entityPath(String field) {
        String path = field == null ? null : FIELDS.get(field);
        if (path == null) {
            throw new RejectedFieldException(
                    field, "Field '" + field + "' is not allowed in filters; allowed fields: " + allowedFields());
        }
        return path;
    }

    /** Whether the field may be used in a filter. */
    public boolean allows(String field) {
        return field != null && FIELDS.containsKey(field);
    }

    /** The public field names a caller may filter on, in a stable order. */
    public List<String> allowedFields() {
        return List.of("name", "category", "price", "stock");
    }
}
