package com.javadeeplab.trace.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import com.javadeeplab.trace.config.TraceProperties;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Removes secrets from everything that leaves the JVM through the trace stream (NFR-003).
 * <p>
 * Masking is key-based for structured data and table/column based for SQL parameters.
 * When in doubt we mask: a missing value in a trace is a lesser evil than a leaked credential.
 */
@Component
public class TraceSanitizer {

    static final String MASK = "***";
    private static final int MAX_COLLECTION_ITEMS = 20;

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password",
            "passwordhash",
            "newpassword",
            "oldpassword",
            "secret",
            "token",
            "accesstoken",
            "refreshtoken",
            "authorization",
            "cookie",
            "set-cookie",
            "credentials",
            "apikey",
            "jwt");

    private static final Pattern SENSITIVE_SQL =
            Pattern.compile("(app_user|password|refresh_token|secret)", Pattern.CASE_INSENSITIVE);

    private final ObjectMapper objectMapper;
    private final int maxLength;

    public TraceSanitizer(ObjectMapper objectMapper, TraceProperties properties) {
        this.objectMapper = objectMapper;
        this.maxLength = properties.maxSummaryLength();
    }

    public boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "");
        return SENSITIVE_KEYS.contains(normalized);
    }

    /** Serializes an arbitrary object to a masked, truncated JSON summary. Never throws. */
    public String summarize(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode tree = objectMapper.valueToTree(toSafeStructure(value, 0));
            mask(tree);
            return truncate(tree.toString());
        } catch (RuntimeException ex) {
            return truncate(value.getClass().getSimpleName());
        }
    }

    /**
     * Converts values to something safe to serialize. JPA entities are NEVER serialized: walking their getters
     * would initialize lazy associations and the observer would itself trigger SQL (observer effect).
     */
    private Object toSafeStructure(Object value, int depth) {
        if (value == null || depth > 3) {
            return value == null ? null : value.getClass().getSimpleName();
        }
        if (isEntity(value)) {
            return describeEntity(value);
        }
        if (value instanceof Optional<?> optional) {
            return optional.map(v -> toSafeStructure(v, depth + 1)).orElse(null);
        }
        if (value instanceof Page<?> page) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("type", "Page");
            result.put("number", page.getNumber());
            result.put("size", page.getSize());
            result.put("totalElements", page.getTotalElements());
            result.put("content", toSafeStructure(page.getContent(), depth + 1));
            return result;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), toSafeStructure(v, depth + 1)));
            return result;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>();
            collection.stream().limit(MAX_COLLECTION_ITEMS).forEach(v -> result.add(toSafeStructure(v, depth + 1)));
            if (collection.size() > MAX_COLLECTION_ITEMS) {
                result.add("… +" + (collection.size() - MAX_COLLECTION_ITEMS) + " more");
            }
            return result;
        }
        if (value instanceof Iterable<?> && !(value instanceof JsonNode)) {
            return value.getClass().getSimpleName();
        }
        return value;
    }

    private static boolean isEntity(Object value) {
        Class<?> type = value.getClass();
        while (type != null && type != Object.class) {
            if (type.isAnnotationPresent(jakarta.persistence.Entity.class)) {
                return true;
            }
            type = type.getSuperclass();
        }
        return false;
    }

    private static String describeEntity(Object entity) {
        String name = entity.getClass().getSimpleName();
        int proxyMarker = name.indexOf("$HibernateProxy");
        if (proxyMarker > 0) {
            name = name.substring(0, proxyMarker) + " (lazy proxy)";
        }
        Object id = null;
        try {
            id = entity.getClass().getMethod("getId").invoke(entity);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // no id accessor: describe by type only
        }
        return name + "{id=" + id + "} [entity — serialize edilmedi]";
    }

    /** Masks structured data (e.g. Hibernate entity state) in place and returns it. */
    public Map<String, Object> maskMap(Map<String, Object> values) {
        values.replaceAll((key, v) -> isSensitiveKey(key) ? MASK : v);
        return values;
    }

    public boolean isSensitiveSql(String sql) {
        return sql != null && SENSITIVE_SQL.matcher(sql).find();
    }

    public String truncate(String text) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "…(" + (text.length() - maxLength) + " chars truncated)";
    }

    private void mask(JsonNode node) {
        if (node instanceof ObjectNode objectNode) {
            for (Map.Entry<String, JsonNode> entry : objectNode.properties()) {
                if (isSensitiveKey(entry.getKey())) {
                    objectNode.put(entry.getKey(), MASK);
                } else {
                    mask(entry.getValue());
                }
            }
        } else if (node != null && node.isArray()) {
            for (JsonNode child : node) {
                mask(child);
            }
        }
    }
}
