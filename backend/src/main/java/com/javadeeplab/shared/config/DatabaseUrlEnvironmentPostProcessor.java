package com.javadeeplab.shared.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Platforms such as Heroku hand the database over as one {@code DATABASE_URL}
 * ({@code postgres://user:password@host:port/database}). When it is set, and no explicit
 * {@code SPRING_DATASOURCE_URL} overrides it, it becomes the JDBC url, username and password.
 * <p>
 * Managed PostgreSQL requires TLS, so {@code sslmode=require} is added unless the URL names its own sslmode
 * (CI passes {@code sslmode=disable} for a local container). Nothing here logs the URL: it carries the password.
 */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String PROPERTY_SOURCE_NAME = "databaseUrl";
    private static final int DEFAULT_PORT = 5432;

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String databaseUrl = environment.getProperty("DATABASE_URL");
        if (databaseUrl == null || databaseUrl.isBlank() || environment.containsProperty("SPRING_DATASOURCE_URL")) {
            return;
        }
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, toDataSourceProperties(databaseUrl)));
    }

    static Map<String, Object> toDataSourceProperties(String databaseUrl) {
        URI uri;
        try {
            uri = URI.create(databaseUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("DATABASE_URL is not a valid URL");
        }
        String scheme = uri.getScheme();
        if (!"postgres".equals(scheme) && !"postgresql".equals(scheme)) {
            throw new IllegalStateException("DATABASE_URL must use the postgres:// scheme");
        }
        String userInfo = uri.getRawUserInfo();
        String path = uri.getRawPath();
        if (uri.getHost() == null || userInfo == null || path == null || path.length() < 2) {
            throw new IllegalStateException("DATABASE_URL must name a host, a user and a database");
        }
        int separator = userInfo.indexOf(':');
        String username = decode(separator < 0 ? userInfo : userInfo.substring(0, separator));
        String password = separator < 0 ? "" : decode(userInfo.substring(separator + 1));
        int port = uri.getPort() == -1 ? DEFAULT_PORT : uri.getPort();

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(
                "spring.datasource.url",
                "jdbc:postgresql://" + uri.getHost() + ":" + port + path + "?" + query(uri.getRawQuery()));
        properties.put("spring.datasource.username", username);
        properties.put("spring.datasource.password", password);
        return properties;
    }

    private static String query(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "sslmode=require";
        }
        return rawQuery.contains("sslmode=") ? rawQuery : "sslmode=require&" + rawQuery;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /** After config data, so the platform URL wins over the JDL_DB_* defaults in application.yml. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
